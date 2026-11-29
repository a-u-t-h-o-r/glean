package com.glean.service;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import tools.jackson.databind.node.ObjectNode;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.glean.ai.SplitOrchestrator;
import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.common.ratelimit.RateLimiter;
import com.glean.common.util.ImageUtil;
import com.glean.common.util.SplitQuality;
import com.glean.common.util.UploadStorage;
import com.glean.config.GleanProperties;
import com.glean.domain.dto.BoxDto;
import com.glean.domain.dto.CreatePageResponse;
import com.glean.domain.dto.CropRequest;
import com.glean.domain.dto.CropResponse;
import com.glean.domain.dto.MergeRequest;
import com.glean.domain.dto.MergeResponse;
import com.glean.domain.dto.PagedResult;
import com.glean.domain.dto.PageResponse;
import com.glean.domain.dto.QuestionResponse;
import com.glean.domain.dto.QuestionSessionSummary;
import com.glean.domain.dto.QuestionSubjectRequest;
import com.glean.domain.dto.QuestionSubjectResponse;
import com.glean.domain.dto.QuestionSummary;
import com.glean.domain.dto.ReparseRequest;
import com.glean.domain.dto.RetryRequest;
import com.glean.domain.dto.RetryResponse;
import com.glean.domain.dto.SkipResponse;
import com.glean.domain.dto.SplitItem;
import com.glean.domain.dto.SplitRequest;
import com.glean.domain.dto.SplitResponse;
import com.glean.domain.entity.IdempotencyRecord;
import com.glean.domain.entity.Page;
import com.glean.domain.entity.Question;
import com.glean.domain.entity.Session;
import com.glean.domain.entity.Subject;
import com.glean.mapper.IdempotencyRecordMapper;
import com.glean.mapper.PageMapper;
import com.glean.mapper.QuestionMapper;
import com.glean.mapper.SessionMapper;
import com.glean.mapper.SubjectMapper;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

/**
 * 页/题（api-spec §5.2）：建页拆题、取页、重拆、页级框选补题、题级框选改题面、合并。
 * 状态机（page.status / question.solve_state）只在本 Service 与 SolveService 推进。
 */
@Service
public class PageService {

    private static final Logger log = LoggerFactory.getLogger(PageService.class);

    /** api-spec §7.2.1：唯一来源，逐字固定。 */
    private static final String NOTE_NOT_RECOGNIZED = "未识别到题目";
    private static final String NOTE_UNAVAILABLE = "解析服务暂不可用，请手动框选或重新拆题";
    private static final Pattern NOTE_TOO_MANY_PATTERN =
            Pattern.compile("^已识别 \\d+ 题，超过 10 题上限，请框选前 10 题$");
    /** 同一条文案的取数版：模型会把「实际识别题数」写在 {N} 里。 */
    private static final Pattern NOTE_TOO_MANY_CAPTURE =
            Pattern.compile("^已识别 (\\d+) 题，超过 10 题上限，请框选前 10 题$");
    private static final String NOTE_TOO_MANY_FALLBACK = "已识别 10 题以上，超过 10 题上限，请框选前 10 题";

    private static final List<String> SOURCES = List.of("PASTE", "UPLOAD", "CAPTURE");
    private static final String EMPTY_BLOCKS = "[]";
    /** A85：低于该置信度算「识别可能有误」，只计数、不参与判定。 */
    private static final BigDecimal LOW_CONFIDENCE = new BigDecimal("0.60");

    /** A118：纯文本建页的正文上限（api-spec v1.29 §5.2 写死 4000 字）。 */
    private static final int MAX_TEXT_CHARS = 4000;
    /** A118：行首编号（阿拉伯数字或中文数字）。 */
    private static final Pattern TEXT_NUMBERING =
            Pattern.compile("^\\s*(?:(\\d{1,2})[.、)）]|([一二三四五六七八九十]+)[、.])");
    private static final String CHINESE_ORDINALS = "一二三四五六七八九十";


    private static final String ENDPOINT_CREATE_PAGE = "POST /api/pages";

    private final PageMapper pageMapper;
    private final QuestionMapper questionMapper;
    private final SessionMapper sessionMapper;
    private final IdempotencyRecordMapper idempotencyMapper;
    private final SplitOrchestrator splitOrchestrator;
    private final UploadStorage storage;
    private final RateLimiter rateLimiter;
    private final GleanProperties props;
    private final ObjectMapper objectMapper;
    /** A122：学科词表（`GET /api/meta/subjects` 与 `PATCH /api/questions/{id}/subject` 共用校验）。 */
    private final SubjectMapper subjectMapper;
    /** A123：按题面关键词推断学科，未命中或多命中一律保持原值。 */
    private final SubjectResolver subjectResolver;

    public PageService(PageMapper pageMapper, QuestionMapper questionMapper, SessionMapper sessionMapper,
            IdempotencyRecordMapper idempotencyMapper, SplitOrchestrator splitOrchestrator, UploadStorage storage,
            RateLimiter rateLimiter, GleanProperties props, ObjectMapper objectMapper, SubjectMapper subjectMapper,
            SubjectResolver subjectResolver) {
        this.pageMapper = pageMapper;
        this.questionMapper = questionMapper;
        this.sessionMapper = sessionMapper;
        this.idempotencyMapper = idempotencyMapper;
        this.splitOrchestrator = splitOrchestrator;
        this.storage = storage;
        this.rateLimiter = rateLimiter;
        this.props = props;
        this.objectMapper = objectMapper;
        this.subjectMapper = subjectMapper;
        this.subjectResolver = subjectResolver;
    }

    // ------------------------------------------------------------------ 建页

    @Transactional
    public CreatePageResponse createPage(Long userId, MultipartFile file, String text, String source, String subject,
            String hint, String idempotencyKey) {
        if (source == null || source.isBlank()) {
            throw validation("source", "source 不能为空");
        }
        if (!SOURCES.contains(source)) {
            throw validation("source", "source 只能是 PASTE/UPLOAD/CAPTURE");
        }
        if (subject != null && !subject.isBlank() && !"MATH".equals(subject) && !"NETWORK".equals(subject)) {
            throw validation("subject", "subject 只能是 MATH 或 NETWORK");
        }
        // v1.29 §5.2：file 与 text 二选一，违反按 GLEAN-2009 处理并给出可操作文案。
        boolean hasFile = file != null && !file.isEmpty();
        boolean hasText = text != null && !text.isBlank();
        if (hasFile && hasText) {
            throw new GleanException(ErrorCode.SPLIT_CROP_INVALID,
                    Map.of("reason", "file 与 text 只能二选一：图片建页不要再传 text，文本建页不要传 file"));
        }
        if (!hasFile && !hasText) {
            throw new GleanException(ErrorCode.SPLIT_CROP_INVALID,
                    Map.of("reason", "file 与 text 必须二选一：请上传一张试卷图片，或粘贴一段题面文本"));
        }
        String trimmedText = hasText ? text.trim() : null;
        if (hasText) {
            if (trimmedText.length() > MAX_TEXT_CHARS) {
                throw new GleanException(ErrorCode.SPLIT_CROP_INVALID,
                        Map.of("reason", "text 超过 " + MAX_TEXT_CHARS + " 字（当前 " + trimmedText.length() + " 字）"));
            }
            if (!"PASTE".equals(source)) {
                throw new GleanException(ErrorCode.SPLIT_CROP_INVALID,
                        Map.of("reason", "纯文本建页 source 必须为 PASTE（当前 " + source + "）"));
            }
        }
        // 契约 v1.5：Idempotency-Key 为必带请求头（api-spec §2.6 / §5.2），缺键或空串按参数校验失败处理。
        // 故意不在 Controller 用 required = true —— 那样只能给出笼统的 9001，这里要带 details.fields。
        if (idempotencyKey == null || idempotencyKey.isBlank()) {
            throw validation("Idempotency-Key", "该请求头必填");
        }
        String key = idempotencyKey.trim();
        if (key.length() > 64) {
            throw validation("Idempotency-Key", "Idempotency-Key 过长");
        }
        if (!rateLimiter.tryAcquire("page:" + userId, 10, Duration.ofMinutes(1))) {
            throw new GleanException(ErrorCode.RATE_LIMITED,
                    Map.of("retryAfter", rateLimiter.retryAfterSeconds("page:" + userId, Duration.ofMinutes(1))));
        }

        CreatePageResponse replayed = replayIfPresent(userId, key);
        if (replayed != null) {
            return replayed;
        }

        if (hasText) {
            return createTextPage(userId, trimmedText, source, subject, key);
        }

        byte[] raw;
        try {
            raw = file == null ? new byte[0] : file.getBytes();
        } catch (Exception e) {
            throw GleanException.of(ErrorCode.IMAGE_FORMAT_UNSUPPORTED);
        }
        if (raw.length == 0) {
            throw GleanException.of(ErrorCode.IMAGE_FORMAT_UNSUPPORTED);
        }
        ImageUtil.Processed processed = ImageUtil.normalize(raw, props.getUpload().getMaxBytes(),
                props.getUpload().getMaxEdgePx());

        SplitOrchestrator.SplitResult split = splitOrchestrator.split(processed.jpegBytes(), subject, hint, userId);
        SplitPlan plan = planFromSplit(split);

        Page page = new Page();
        page.setUserId(userId);
        page.setStatus(plan.status);
        page.setSource(source);
        page.setImagePath("");
        page.setImageWidth(processed.width());
        page.setImageHeight(processed.height());
        page.setImageBytes(processed.jpegBytes().length);
        page.setQuestionCount(0);
        page.setDetectNote(plan.detectNote);
        pageMapper.insert(page);

        String imagePath = storage.pagePath(page.getId());
        storage.save(imagePath, processed.jpegBytes());
        page.setImagePath(imagePath);
        pageMapper.updateById(page);

        List<Question> questions = insertQuestions(page, plan.questions, "AUTO_SPLIT");
        page.setQuestionCount(questions.size());
        pageMapper.updateById(page);
        logSplitQuality(page, questions);

        CreatePageResponse response = toCreateResponse(page, questions, false);
        rememberIdempotency(userId, key, response);
        return response;
    }

    /**
     * 纯文本建页（api-spec v1.29 §5.2）：不走识图模型，按「空行分块 + 行首编号」确定性切题。
     * 页不落图：image_path / image_width / image_height / image_bytes 保持 NULL（V15 已放宽约束）。
     */
    private CreatePageResponse createTextPage(Long userId, String text, String source, String subject, String key) {
        List<QueryPlan> plans = splitTextToPlans(text, subject);
        SplitPlan plan = plans.isEmpty()
                ? new SplitPlan("needs_review", NOTE_NOT_RECOGNIZED, List.of())
                : new SplitPlan("parsed", null, plans);

        Page page = new Page();
        page.setUserId(userId);
        page.setStatus(plan.status);
        page.setSource(source);
        page.setQuestionCount(0);
        page.setDetectNote(plan.detectNote);
        pageMapper.insert(page);

        List<Question> questions = insertQuestions(page, plan.questions, "MANUAL_SPLIT");
        page.setQuestionCount(questions.size());
        pageMapper.updateById(page);
        logSplitQuality(page, questions);
        log.info("text page created: pageId={}, chars={}, questions={}", page.getId(), text.length(), questions.size());

        CreatePageResponse response = toCreateResponse(page, questions, false);
        rememberIdempotency(userId, key, response);
        return response;
    }

    /**
     * 把粘贴文本切成题：先按空行分块；若某块内部还有行首编号（{@code 1.} {@code 2、} {@code (3)} {@code 一、}）
     * 且编号从 1 起连续，则按编号再切一层。切不动就整段作为一道题 —— 有内容就必须能解题，不因格式判失败。
     */
    private List<QueryPlan> splitTextToPlans(String text, String subject) {
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        List<QueryPlan> plans = new ArrayList<>();
        for (String block : normalized.split("\n\\s*\n+")) {
            String trimmed = block.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            List<String> pieces = splitByNumbering(trimmed);
            for (String piece : pieces) {
                String stem = piece.trim();
                if (!stem.isEmpty()) {
                    plans.add(new QueryPlan(resolveTextSubject(subject, stem), stem));
                }
            }
        }
        return plans;
    }

    /** 行首编号切分：编号必须在 1..n 连续出现（否则整块不切，避免把「1. 已知…」当成独立一题）。 */
    private List<String> splitByNumbering(String block) {
        String[] lines = block.split("\n");
        List<Integer> starts = new ArrayList<>();
        List<Integer> numbers = new ArrayList<>();
        for (int i = 0; i < lines.length; i++) {
            Matcher matcher = TEXT_NUMBERING.matcher(lines[i]);
            if (!matcher.find()) {
                continue;
            }
            int number = textNumber(matcher.group(1), matcher.group(2));
            if (number < 0) {
                continue;
            }
            if (numbers.isEmpty()) {
                if (number == 1) {
                    numbers.add(number);
                    starts.add(i);
                }
                continue;
            }
            if (number == numbers.get(numbers.size() - 1) + 1) {
                numbers.add(number);
                starts.add(i);
            } else {
                return List.of(block);
            }
        }
        if (numbers.size() < 2) {
            return List.of(block);
        }
        List<String> pieces = new ArrayList<>();
        for (int i = 0; i < starts.size(); i++) {
            int from = starts.get(i);
            int to = i + 1 < starts.size() ? starts.get(i + 1) : lines.length;
            pieces.add(String.join("\n", List.of(lines).subList(from, to)));
        }
        // 编号块之前的前言（如试卷标题）并进第一题，避免丢内容。
        if (starts.get(0) > 0) {
            String preface = String.join("\n", List.of(lines).subList(0, starts.get(0))).trim();
            if (!preface.isEmpty()) {
                pieces.set(0, preface + "\n" + pieces.get(0));
            }
        }
        return pieces;
    }

    private int textNumber(String arabic, String chinese) {
        if (arabic != null) {
            try {
                return Integer.parseInt(arabic);
            } catch (NumberFormatException e) {
                return -1;
            }
        }
        if (chinese != null) {
            int index = CHINESE_ORDINALS.indexOf(chinese);
            return index < 0 ? -1 : index + 1;
        }
        return -1;
    }

    /** 文本建页的学科：用户显式给了就用它，否则中文关键词粗判，判不出落 MATH（不调模型）。 */
    private String resolveTextSubject(String subjectHint, String stem) {
        if (subjectHint != null && !subjectHint.isBlank()) {
            return subjectHint;
        }
        if (stem.contains("TCP") || stem.contains("UDP") || stem.contains("IP 地址") || stem.contains("子网")
                || stem.contains("交换机") || stem.contains("路由器") || stem.contains("拥塞") || stem.contains("三次握手")
                || stem.contains("计算机网络") || stem.contains("以太网") || stem.contains("协议")) {
            return "NETWORK";
        }
        return "MATH";
    }

    /** 幂等重放：同 key 同用户且 ≤30 分钟返回首次结果（replayed=true）；>30 分钟视为新请求。 */
    private CreatePageResponse replayIfPresent(Long userId, String key) {
        if (key == null) {
            return null;
        }
        IdempotencyRecord record = idempotencyMapper.selectById(key);
        if (record == null) {
            return null;
        }
        if (!userId.equals(record.getUserId())) {
            throw GleanException.of(ErrorCode.IDEMPOTENCY_CONFLICT);
        }
        OffsetDateTime created = record.getCreatedAt();
        boolean fresh = created == null || created.isAfter(OffsetDateTime.now().minusMinutes(
                props.getUpload().getIdempotencyRetentionDays() * 24L * 60L));
        if (!fresh) {
            idempotencyMapper.deleteById(key);
            return null;
        }
        try {
            JsonNode node = objectMapper.readTree(record.getResponseJson());
            List<QuestionSummary> summaries = new ArrayList<>();
            JsonNode questionsNode = node.get("questions");
            if (questionsNode != null && questionsNode.isArray()) {
                for (JsonNode item : questionsNode) {
                    summaries.add(objectMapper.treeToValue(item, QuestionSummary.class));
                }
            }
            return new CreatePageResponse(node.get("pageId").asLong(), node.get("status").asString(),
                    node.get("source").asString(), node.get("imageWidth").asInt(),
                    node.get("imageHeight").asInt(), node.get("questionCount").asInt(),
                    node.hasNonNull("detectNote") ? node.get("detectNote").asString() : null, summaries, true);
        } catch (Exception e) {
            log.warn("幂等记录反序列化失败 key={} err={}", key, e.toString());
            return null;
        }
    }

    private void rememberIdempotency(Long userId, String key, CreatePageResponse response) {
        if (key == null) {
            return;
        }
        IdempotencyRecord record = new IdempotencyRecord();
        record.setKey(key);
        record.setUserId(userId);
        record.setEndpoint(ENDPOINT_CREATE_PAGE);
        record.setStatusCode(201);
        try {
            record.setResponseJson(objectMapper.writeValueAsString(response));
        } catch (Exception e) {
            record.setResponseJson(null);
        }
        try {
            idempotencyMapper.insert(record);
        } catch (Exception e) {
            throw GleanException.of(ErrorCode.IDEMPOTENCY_CONFLICT);
        }
    }

    // ------------------------------------------------------------------ 取页

    @Transactional(readOnly = true)
    public PageResponse getPage(Long userId, Long pageId) {
        Page page = loadOwnedPage(userId, pageId);
        return toPageResponse(page, activeQuestions(page.getId()));
    }

    // ------------------------------------------------------------------ 重拆

    @Transactional
    public PageResponse reparse(Long userId, Long pageId, ReparseRequest request) {
        Page page = loadOwnedPage(userId, pageId);
        byte[] original = storage.read(page.getImagePath());
        String hint = request == null ? null : request.hint();
        boolean keepExisting = request != null && Boolean.TRUE.equals(request.keepExisting());

        SplitOrchestrator.SplitResult split = splitOrchestrator.split(original, null, hint, userId);
        if (split.failed()) {
            throw new GleanException(ErrorCode.SPLIT_FAILED, Map.of("suggest", "请调整提示后重新拆题，或手动框选补题"));
        }
        if (split.questions().isEmpty()) {
            throw new GleanException(ErrorCode.SPLIT_FAILED, Map.of("suggest", "请手动框选题目区域补题"));
        }
        SplitPlan plan = planFromSplit(split);

        int nextOrder = 0;
        if (keepExisting) {
            List<Question> keep = new ArrayList<>();
            for (Question existing : activeQuestions(page.getId())) {
                if ("done".equals(existing.getSolveState())) {
                    keep.add(existing);
                    nextOrder = Math.max(nextOrder, existing.getOrderIndex() + 1);
                }
            }
            softDeleteQuestions(page.getId(), keep.stream().map(Question::getId).toList());
        } else {
            softDeleteQuestions(page.getId(), List.of());
        }

        List<QueryPlan> fresh = plan.questions;
        List<Question> inserted = new ArrayList<>();
        for (int i = 0; i < fresh.size(); i++) {
            Question question = new Question();
            question.setPageId(page.getId());
            question.setUserId(userId);
            question.setOrderIndex(nextOrder + i);
            question.setSubject(fresh.get(i).subject);
            question.setStemMd(fresh.get(i).stemMd);
            question.setStemBlocks(EMPTY_BLOCKS);
            question.setSplitConfidence(SplitQuality.scaleConfidence(fresh.get(i).confidence()));
            question.setSplitBbox(bboxJson(fresh.get(i), page.getId(), nextOrder + i));
            question.setSolveState("pending");
            question.setCreateSource("AUTO_SPLIT");
            questionMapper.insert(question);
            inserted.add(question);
        }

        List<Question> all = activeQuestions(page.getId());
        applyQuestionCount(page, all.size(), plan.detectNote);
        logSplitQuality(page, all);
        return toPageResponse(page, all);
    }

    private record QueryPlan(String subject, String stemMd, Double confidence,
            Double bboxX, Double bboxY, Double bboxW, Double bboxH) {

        /** 手工动作（crop/merge/split）没有识图信号，两个只读字段留 null。 */
        QueryPlan(String subject, String stemMd) {
            this(subject, stemMd, null, null, null, null, null);
        }
    }

    private record SplitPlan(String status, String detectNote, List<QueryPlan> questions) {
    }

    private SplitPlan planFromSplit(SplitOrchestrator.SplitResult split) {
        int max = props.getGate().getMaxQuestionsPerPage();
        if (split.failed()) {
            return new SplitPlan("needs_review", NOTE_UNAVAILABLE, List.of());
        }
        if (split.questions().isEmpty()) {
            return new SplitPlan("needs_review", NOTE_NOT_RECOGNIZED, List.of());
        }
        if (split.questions().size() > max) {
            String note = tooManyNote(split.questions().size());
            List<QueryPlan> kept = new ArrayList<>();
            for (int i = 0; i < max; i++) {
                SplitOrchestrator.SplitQuestion question = split.questions().get(i);
                kept.add(new QueryPlan(question.subject(), question.stemMd(), question.confidence(),
                        question.bboxX(), question.bboxY(), question.bboxW(), question.bboxH()));
            }
            return new SplitPlan("needs_review", note, kept);
        }
        List<QueryPlan> all = new ArrayList<>();
        for (SplitOrchestrator.SplitQuestion question : split.questions()) {
            all.add(new QueryPlan(question.subject(), question.stemMd(), question.confidence(),
                    question.bboxX(), question.bboxY(), question.bboxW(), question.bboxH()));
        }
        // 模型按提示词只输出前 10 题时，size() 恒 ≤ max，超限只能从模型自报的 detectNote 读出来。
        // 但模型的自报不可全信（实测同一张 6 题图也会谎报「超过 10 题上限」），
        // 故只在「本页确实拿到 max 条」时才采信：不足 max 条说明没有被截断，自报超限一律忽略。
        String modelNote = split.detectNote();
        if (modelNote != null && all.size() >= max) {
            Matcher matcher = NOTE_TOO_MANY_CAPTURE.matcher(modelNote.trim());
            if (matcher.matches()) {
                int detected = Integer.parseInt(matcher.group(1));
                String note = detected > max ? modelNote.trim() : NOTE_TOO_MANY_FALLBACK;
                return new SplitPlan("needs_review", note, all);
            }
        }
        return new SplitPlan("parsed", null, all);
    }

    /** {N} = 本页实际识别题数（必须 >10）；文案不符正则时回落固定兜底句（§7.2.1）。 */
    private String tooManyNote(int detected) {
        String text = "已识别 " + detected + " 题，超过 10 题上限，请框选前 10 题";
        return NOTE_TOO_MANY_PATTERN.matcher(text).matches() ? text : NOTE_TOO_MANY_FALLBACK;
    }

    // ------------------------------------------------------------------ 框选补题

    @Transactional
    public CropResponse pageCrop(Long userId, Long pageId, CropRequest request) {
        Page page = loadOwnedPage(userId, pageId);
        BoxDto box = validateBox(request == null ? null : request.box());
        byte[] original = storage.read(page.getImagePath());
        ImageUtil.Processed cropped = cropBytes(original, box);

        String stemMd = request == null ? null : trimToNull(request.stemMd());
        if (stemMd == null) {
            stemMd = splitOrchestrator.recognizeSingle(cropped.jpegBytes(), userId);
        }
        if (stemMd == null || stemMd.isBlank()) {
            throw new GleanException(ErrorCode.SPLIT_CROP_INVALID,
                    Map.of("reason", "无法识别框选区域，请手动输入题面"));
        }

        List<Question> existing = activeQuestions(page.getId());
        int nextOrder = 0;
        String subject = "MATH";
        for (Question question : existing) {
            nextOrder = Math.max(nextOrder, question.getOrderIndex() + 1);
            if (question.getSubject() != null) {
                subject = question.getSubject();
            }
        }

        Question question = new Question();
        question.setPageId(page.getId());
        question.setUserId(userId);
        question.setOrderIndex(nextOrder);
        question.setSubject(subject);
        question.setStemMd(stemMd);
        question.setStemBlocks(EMPTY_BLOCKS);
        question.setSolveState("pending");
        question.setCreateSource("MANUAL_CROP");
        questionMapper.insert(question);
        storage.save(storage.cropPath(question.getId()), cropped.jpegBytes());

        List<Question> all = activeQuestions(page.getId());
        applyQuestionCount(page, all.size(), null);
        return new CropResponse(toQuestionResponse(question));
    }

    @Transactional
    public CropResponse questionCrop(Long userId, Long questionId, CropRequest request) {
        Question question = loadOwnedQuestion(userId, questionId);
        Page page = loadOwnedPage(userId, question.getPageId());
        BoxDto box = validateBox(request == null ? null : request.box());
        byte[] original = storage.read(page.getImagePath());
        ImageUtil.Processed cropped = cropBytes(original, box);

        String stemMd = request == null ? null : trimToNull(request.stemMd());
        if (stemMd == null) {
            stemMd = splitOrchestrator.recognizeSingle(cropped.jpegBytes(), userId);
        }
        if (stemMd == null || stemMd.isBlank()) {
            throw new GleanException(ErrorCode.SPLIT_CROP_INVALID,
                    Map.of("reason", "无法识别框选区域，请手动输入题面"));
        }
        question.setStemMd(stemMd);
        question.setStemBlocks(EMPTY_BLOCKS);
        // api-spec v1.16 §5.2：原状态为 invalid 时，替换题面成功后置回 pending（题面已修好，可重新求解）。
        if ("invalid".equals(question.getSolveState())) {
            question.setSolveState("pending");
            question.setErrorMessage(null);
        }
        questionMapper.updateById(question);
        storage.save(storage.cropPath(question.getId()), cropped.jpegBytes());
        return new CropResponse(toQuestionResponse(question));
    }

    // ------------------------------------------------------------------ 合并

    @Transactional
    public MergeResponse merge(Long userId, Long pageId, MergeRequest request) {
        Page page = loadOwnedPage(userId, pageId);
        if (request == null || request.questionIds() == null || request.questionIds().size() < 2) {
            throw GleanException.of(ErrorCode.MERGE_INVALID);
        }
        String strategy = request.strategy() == null ? "concat" : request.strategy();
        if (!"concat".equals(strategy)) {
            throw validation("strategy", "strategy 目前只支持 concat");
        }
        List<Long> ids = new ArrayList<>(new LinkedHashSet<>(request.questionIds()));
        if (ids.size() != request.questionIds().size() || ids.contains(null)) {
            throw GleanException.of(ErrorCode.MERGE_INVALID);
        }
        List<Question> found = new ArrayList<>();
        for (Long id : ids) {
            Question question = questionMapper.selectById(id);
            if (question == null || question.getDeletedAt() != null) {
                throw GleanException.of(ErrorCode.MERGE_INVALID);
            }
            if (!question.getUserId().equals(userId)) {
                throw GleanException.forbidden();
            }
            if (!question.getPageId().equals(pageId)) {
                throw GleanException.of(ErrorCode.MERGE_INVALID);
            }
            found.add(question);
        }
        boolean keepOrder = request.keepOrder() == null || Boolean.TRUE.equals(request.keepOrder());
        if (keepOrder) {
            found.sort((a, b) -> Integer.compare(a.getOrderIndex(), b.getOrderIndex()));
        } else {
            found.sort((a, b) -> Integer.compare(ids.indexOf(a.getId()), ids.indexOf(b.getId())));
        }
        boolean hasDone = found.stream().anyMatch(q -> "done".equals(q.getSolveState()));
        if (hasDone && !Boolean.TRUE.equals(request.confirmDiscard())) {
            throw new GleanException(ErrorCode.MERGE_INVALID,
                    Map.of("reason", "含已解答题目，需确认丢弃后再合并"));
        }

        StringBuilder stem = new StringBuilder();
        for (Question question : found) {
            if (!stem.isEmpty()) {
                stem.append("\n\n");
            }
            stem.append(question.getStemMd());
        }
        int minOrder = found.stream().mapToInt(Question::getOrderIndex).min().orElse(0);
        String subject = found.get(0).getSubject();

        List<Long> removedIds = new ArrayList<>();
        for (Question question : found) {
            question.setDeletedAt(OffsetDateTime.now());
            questionMapper.updateById(question);
            removedIds.add(question.getId());
        }

        Question merged = new Question();
        merged.setPageId(pageId);
        merged.setUserId(userId);
        merged.setOrderIndex(minOrder);
        merged.setSubject(subject);
        merged.setStemMd(stem.toString());
        merged.setStemBlocks(EMPTY_BLOCKS);
        merged.setSolveState("pending");
        merged.setCreateSource("MANUAL_SPLIT");
        merged.setMergedFrom(toJsonArray(ids));
        questionMapper.insert(merged);

        List<Question> all = activeQuestions(pageId);
        applyQuestionCount(page, all.size(), null);
        return new MergeResponse(toQuestionResponse(merged), removedIds);
    }

    // ------------------------------------------------------------------ 单题读取

    @Transactional(readOnly = true)
    public QuestionResponse getQuestion(Long userId, Long questionId) {
        return toQuestionResponse(loadOwnedQuestion(userId, questionId));
    }

    /**
     * A122（api-spec v1.29 §5.2）：用户手改学科。只改 {@code question.subject}，**不重算已完成的解答**；
     * 同值重复提交返回 200（幂等）。词条不存在或非 ACTIVE → `GLEAN-2009` + `details.reason`。
     */
    @Transactional
    public QuestionSubjectResponse updateSubject(Long userId, Long questionId, QuestionSubjectRequest request) {
        if (request == null || request.subject() == null || request.subject().isBlank()) {
            throw validation("subject", "subject 必填");
        }
        if (!rateLimiter.tryAcquire("question-subject:" + userId, 30, Duration.ofMinutes(1))) {
            throw new GleanException(ErrorCode.RATE_LIMITED,
                    Map.of("retryAfter", rateLimiter.retryAfterSeconds("question-subject:" + userId,
                            Duration.ofMinutes(1))));
        }
        String code = request.subject().trim();
        Subject subject = subjectMapper.selectById(code);
        if (subject == null) {
            throw new GleanException(ErrorCode.SPLIT_CROP_INVALID,
                    Map.of("reason", "学科 " + code + " 不在学科词表内，请先从 GET /api/meta/subjects 取可用学科"));
        }
        if (!"ACTIVE".equals(subject.getStatus())) {
            throw new GleanException(ErrorCode.SPLIT_CROP_INVALID,
                    Map.of("reason", "学科 " + code + " 当前状态为 " + subject.getStatus() + "，仅可改为 ACTIVE 学科"));
        }
        Question question = loadOwnedQuestion(userId, questionId);
        if (!code.equals(question.getSubject())) {
            Question patch = new Question();
            patch.setId(question.getId());
            patch.setSubject(code);
            questionMapper.updateById(patch);
            question.setSubject(code);
        }
        return new QuestionSubjectResponse(question.getId(), question.getSubject(), OffsetDateTime.now());
    }

    /** 供 SolveService 复用：取本人题目。 */
    @Transactional(readOnly = true)
    public Question loadOwnedQuestion(Long userId, Long questionId) {
        Question question = questionMapper.selectById(questionId);
        if (question == null || question.getDeletedAt() != null) {
            throw GleanException.notFound();
        }
        if (!question.getUserId().equals(userId)) {
            throw GleanException.forbidden();
        }
        return question;
    }

    // ------------------------------------------------------------------ 题目列表 / 拆题 / 跳过 / 重试

    /** GET /api/questions（api-spec §5.2）：本人题目分页，1-based，恒返 items/page/size/total/hasNext。 */
    @Transactional(readOnly = true)
    public PagedResult<QuestionSummary> listQuestions(Long userId, Integer page, Integer size, String subject,
            String solveState, Long pageId, String sort) {
        int current = page == null || page < 1 ? 1 : page;
        int pageSize = size == null || size < 1 ? 20 : Math.min(size, 100);
        LambdaQueryWrapper<Question> query = Wrappers.<Question>lambdaQuery()
                .eq(Question::getUserId, userId)
                .isNull(Question::getDeletedAt);
        if (subject != null && !subject.isBlank()) {
            query.eq(Question::getSubject, subject);
        }
        if (solveState != null && !solveState.isBlank()) {
            query.eq(Question::getSolveState, solveState);
        }
        if (pageId != null) {
            query.eq(Question::getPageId, pageId);
        }
        boolean asc = "createdAt_asc".equals(sort);
        query.orderBy(true, asc, Question::getCreatedAt).orderBy(true, asc, Question::getId);
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<Question> result = questionMapper.selectPage(
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(current, pageSize), query);
        List<QuestionSummary> items = new ArrayList<>();
        for (Question question : result.getRecords()) {
            items.add(new QuestionSummary(question.getId(), question.getOrderIndex(), question.getSubject(),
                    question.getStemMd(), jsonOrEmpty(question.getStemBlocks()),
                    question.getSplitConfidence(), jsonOrNull(question.getSplitBbox()), question.getSolveState(),
                    question.getShortAnswer()));
        }
        return PagedResult.of(items, current, pageSize, result.getTotal());
    }

    /** GET /api/questions/{questionId}/sessions：该题的历史会话（新在前）。 */
    @Transactional(readOnly = true)
    public PagedResult<QuestionSessionSummary> listQuestionSessions(Long userId, Long questionId, Integer page,
            Integer size) {
        loadOwnedQuestion(userId, questionId);
        int current = page == null || page < 1 ? 1 : page;
        int pageSize = size == null || size < 1 ? 20 : Math.min(size, 100);
        com.baomidou.mybatisplus.extension.plugins.pagination.Page<Session> result = sessionMapper.selectPage(
                new com.baomidou.mybatisplus.extension.plugins.pagination.Page<>(current, pageSize),
                Wrappers.<Session>lambdaQuery()
                        .eq(Session::getUserId, userId)
                        .eq(Session::getQuestionId, questionId)
                        .orderByDesc(Session::getId));
        List<QuestionSessionSummary> items = new ArrayList<>();
        for (Session session : result.getRecords()) {
            items.add(new QuestionSessionSummary(session.getId(), session.getMode(), session.getTitle(),
                    session.getLastActiveAt()));
        }
        return PagedResult.of(items, current, pageSize, result.getTotal());
    }

    /**
     * POST /api/questions/{questionId}/split（api-spec §5.2）：人工拆题。
     * 原题软删，新题按原 orderIndex 位置插入，后续题顺延；不重新调视觉模型。错误只有 GLEAN-2009。
     */
    @Transactional
    public SplitResponse split(Long userId, Long questionId, SplitRequest request) {
        Question origin = loadOwnedQuestion(userId, questionId);
        List<String> stems = new ArrayList<>();
        if (request != null && request.splits() != null) {
            for (SplitItem item : request.splits()) {
                String stem = item == null ? null : trimToNull(item.stemMd());
                if (stem != null) {
                    stems.add(stem);
                }
            }
        }
        if (stems.size() < 2 || stems.size() > 10) {
            throw new GleanException(ErrorCode.SPLIT_CROP_INVALID,
                    Map.of("reason", "拆题数量需在 2–10 之间，且每段题面不能为空"));
        }
        int shift = stems.size() - 1;
        Page page = loadOwnedPage(userId, origin.getPageId());
        int originIndex = origin.getOrderIndex() == null ? 0 : origin.getOrderIndex();
        // 先给原位置之后的题让出 shift 个空位。(page_id, order_index) 是唯一索引且不可延迟，
        // 一次性 +shift 会在语句执行中途撞已有行，故分两步：先搬到负数区（与正数互不冲突），再归位。
        questionMapper.update(null, Wrappers.<Question>lambdaUpdate()
                .eq(Question::getPageId, page.getId())
                .isNull(Question::getDeletedAt)
                .gt(Question::getOrderIndex, originIndex)
                .setSql("order_index = -(order_index + 1)"));
        questionMapper.update(null, Wrappers.<Question>lambdaUpdate()
                .eq(Question::getPageId, page.getId())
                .isNull(Question::getDeletedAt)
                .lt(Question::getOrderIndex, 0)
                .setSql("order_index = -order_index - 1 + " + shift));
        // 原题软删，让出它自己的 orderIndex
        Question delete = new Question();
        delete.setId(origin.getId());
        delete.setDeletedAt(OffsetDateTime.now());
        questionMapper.updateById(delete);

        List<Question> inserted = new ArrayList<>();
        for (int i = 0; i < stems.size(); i++) {
            Question question = new Question();
            question.setPageId(page.getId());
            question.setUserId(userId);
            question.setOrderIndex(originIndex + i);
            question.setSubject(origin.getSubject());
            question.setStemMd(stems.get(i));
            question.setStemBlocks(EMPTY_BLOCKS);
            question.setSolveState("pending");
            question.setCreateSource("MANUAL_SPLIT");
            questionMapper.insert(question);
            inserted.add(question);
        }
        List<Question> actives = activeQuestions(page.getId());
        applyQuestionCount(page, actives.size(), null);
        List<QuestionResponse> responses = new ArrayList<>();
        for (Question question : inserted) {
            responses.add(toQuestionResponse(question));
        }
        return new SplitResponse(responses);
    }

    /** POST /api/questions/{questionId}/skip：置 skipped（running 不可跳过 → 3003）。 */
    @Transactional
    public SkipResponse skip(Long userId, Long questionId) {
        Question question = loadOwnedQuestion(userId, questionId);
        String state = question.getSolveState();
        if ("running".equals(state)) {
            throw new GleanException(ErrorCode.SOLVE_BUSY, Map.of("retryAfter", 5, "reason", "题目正在解答中，稍后再试"));
        }
        if ("done".equals(state)) {
            throw new GleanException(ErrorCode.SESSION_ARCHIVED, Map.of("reason", "题目已解答完成；如需重做请先 retry"));
        }
        // api-spec v1.16 §5.2：invalid 题「放弃」是幂等成功（继续走下面的置 skipped）。
        question.setSolveState("skipped");
        question.setErrorMessage(null);
        questionMapper.update(null, Wrappers.<Question>lambdaUpdate()
                .eq(Question::getId, questionId)
                .set(Question::getSolveState, "skipped")
                .set(Question::getErrorMessage, null));
        return new SkipResponse(questionId, "skipped");
    }

    /**
     * POST /api/questions/{questionId}/retry：failed/done 后重解。
     * 新建一条 mode='SOLVE' 会话（旧解答保留可回看），题目回到 running；已有 running → 3003。
     */
    @Transactional
    public RetryResponse retry(Long userId, Long questionId, RetryRequest request) {
        Question question = loadOwnedQuestion(userId, questionId);
        if ("running".equals(question.getSolveState())) {
            throw new GleanException(ErrorCode.SOLVE_BUSY, Map.of("retryAfter", 5, "reason", "题目正在解答中，稍后再试"));
        }
        // api-spec v1.16 §5.2：invalid 不可直接 retry（同一条残题重跑还是无效），必须先 crop 换题面。
        if ("invalid".equals(question.getSolveState())) {
            throw new GleanException(ErrorCode.SESSION_ARCHIVED,
                    Map.of("reason", "题面疑似不完整，先用 POST /api/questions/" + questionId + "/crop 替换题面再解"));
        }
        Session session = new Session();
        session.setUserId(userId);
        session.setQuestionId(questionId);
        session.setMode("SOLVE");
        session.setTitle(titleOf(question.getStemMd()));
        session.setLastActiveAt(OffsetDateTime.now());
        sessionMapper.insert(session);

        questionMapper.update(null, Wrappers.<Question>lambdaUpdate()
                .eq(Question::getId, questionId)
                .set(Question::getSolveState, "running")
                .set(Question::getErrorMessage, null));
        return new RetryResponse(questionId, "running", session.getId());
    }

    private String titleOf(String stemMd) {
        String title = stemMd == null ? "" : stemMd.replaceAll("\\s+", " ").trim();
        return title.length() <= 60 ? title : title.substring(0, 60);
    }
    // ------------------------------------------------------------------ 内部工具

    private Page loadOwnedPage(Long userId, Long pageId) {
        Page page = pageMapper.selectById(pageId);
        if (page == null || page.getDeletedAt() != null) {
            throw GleanException.notFound();
        }
        if (!page.getUserId().equals(userId)) {
            throw GleanException.forbidden();
        }
        return page;
    }

    private List<Question> activeQuestions(Long pageId) {
        return questionMapper.selectList(Wrappers.<Question>lambdaQuery()
                .eq(Question::getPageId, pageId)
                .isNull(Question::getDeletedAt)
                .orderByAsc(Question::getOrderIndex));
    }

    private List<Question> insertQuestions(Page page, List<QueryPlan> plans, String createSource) {
        List<Question> inserted = new ArrayList<>();
        for (int i = 0; i < plans.size(); i++) {
            Question question = new Question();
            question.setPageId(page.getId());
            question.setUserId(page.getUserId());
            question.setOrderIndex(i);
            // A123：关键词唯一命中且该学科 ACTIVE 才改写；未命中/多命中保持原值（plan.subject）。
            String resolvedSubject = subjectResolver.resolve(plans.get(i).stemMd);
            question.setSubject(resolvedSubject == null ? plans.get(i).subject : resolvedSubject);
            question.setStemMd(plans.get(i).stemMd);
            question.setStemBlocks(EMPTY_BLOCKS);
            question.setSplitConfidence(SplitQuality.scaleConfidence(plans.get(i).confidence()));
            question.setSplitBbox(bboxJson(plans.get(i), page.getId(), i));
            question.setSolveState("pending");
            question.setCreateSource(createSource);
            questionMapper.insert(question);
            inserted.add(question);
        }
        return inserted;
    }

    /** 软删该页题目，keepIds 里的保留。 */
    private void softDeleteQuestions(Long pageId, List<Long> keepIds) {
        var update = Wrappers.<Question>lambdaUpdate()
                .eq(Question::getPageId, pageId)
                .isNull(Question::getDeletedAt)
                .set(Question::getDeletedAt, OffsetDateTime.now());
        if (!keepIds.isEmpty()) {
            update.notIn(Question::getId, keepIds);
        }
        questionMapper.update(null, update);
    }

    /** 纠正动作后重算题数与页面状态（§4.3：≥1 题转 parsed）。 */
    private void applyQuestionCount(Page page, int count, String detectNote) {
        page.setQuestionCount(count);
        String status;
        if (detectNote != null) {
            status = "needs_review";
        } else if (count >= 1) {
            status = "parsed";
        } else {
            status = "needs_review";
        }
        page.setStatus(status);
        page.setDetectNote(detectNote);
        // updateById 默认跳过 null 字段，detect_note 需要显式置空，否则旧提示会挂在 parsed 页面上。
        pageMapper.update(null, Wrappers.<Page>lambdaUpdate()
                .eq(Page::getId, page.getId())
                .set(Page::getQuestionCount, count)
                .set(Page::getStatus, status)
                .set(Page::getDetectNote, detectNote));
    }

    private BoxDto validateBox(BoxDto box) {
        if (box == null || box.x() == null || box.y() == null || box.w() == null || box.h() == null) {
            throw GleanException.of(ErrorCode.SPLIT_CROP_INVALID);
        }
        double x = box.x();
        double y = box.y();
        double w = box.w();
        double h = box.h();
        if (x < 0 || y < 0 || w <= 0 || h <= 0 || x + w > 1.0001 || y + h > 1.0001) {
            throw GleanException.of(ErrorCode.SPLIT_CROP_INVALID);
        }
        return box;
    }

    private ImageUtil.Processed cropBytes(byte[] pageJpeg, BoxDto box) {
        try {
            return ImageUtil.crop(ImageUtil.readJpeg(pageJpeg), box.x(), box.y(), box.w(), box.h());
        } catch (GleanException e) {
            throw e;
        } catch (Exception e) {
            throw GleanException.of(ErrorCode.SPLIT_CROP_INVALID);
        }
    }

    private GleanException validation(String field, String message) {
        return new GleanException(ErrorCode.VALIDATION_FAILED, Map.of("fields", Map.of(field, message)));
    }

    private String trimToNull(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    private String toJsonArray(List<Long> ids) {
        StringBuilder json = new StringBuilder("[");
        for (int i = 0; i < ids.size(); i++) {
            if (i > 0) {
                json.append(',');
            }
            json.append(ids.get(i));
        }
        return json.append(']').toString();
    }

    private JsonNode jsonOrNull(String json) {
        try {
            return json == null || json.isBlank() ? null : objectMapper.readTree(json);
        } catch (Exception e) {
            return null;
        }
    }

    /** 置信度落到 numeric(3,2)：clamp 0~1 并保留两位；null 保持 null（= 模型未提供）。 */

    /**
     * bbox 只写「四项都齐」的情况；缺任一项就整条留 null（部分 bbox 对前端没有意义）。
     *
     * <p>A132（todos-035）：模型给的是相对比例，但实测会出现 {@code y+h>1}（如 y=1.08,h=0.22），
     * 前端按比例裁切会越界，故落库前 clamp：x/y 截到 [0,1]，w ≤ 1-x、h ≤ 1-y；越界打 WARN 留痕。</p>
     */
    private String bboxJson(QueryPlan plan, Long pageId, Integer orderIndex) {
        if (plan.bboxX() == null || plan.bboxY() == null || plan.bboxW() == null || plan.bboxH() == null) {
            return null;
        }
        double x = plan.bboxX();
        double y = plan.bboxY();
        double w = plan.bboxW();
        double h = plan.bboxH();
        double[] clamped = SplitQuality.clampBbox(x, y, w, h);
        if (SplitQuality.bboxChanged(x, y, w, h, clamped)) {
            log.warn("split bbox out of range, clamped: pageId={} orderIndex={} raw={},{},{},{} -> {},{},{},{}",
                    pageId, orderIndex, x, y, w, h, clamped[0], clamped[1], clamped[2], clamped[3]);
        }
        ObjectNode node = objectMapper.createObjectNode();
        node.put("x", clamped[0]);
        node.put("y", clamped[1]);
        node.put("w", clamped[2]);
        node.put("h", clamped[3]);
        return node.toString();
    }

    /**
     * A85 拆题后的四条确定性自检（不调用模型、不改数据，只落一行汇总日志）：
     * 题目数与 questionCount 一致、每题 stemMd 非空、选项字母连续、页内 orderIndex 唯一。
     */
    private void logSplitQuality(Page page, List<Question> questions) {
        long emptyStem = questions.stream()
                .filter(q -> q.getStemMd() == null || q.getStemMd().isBlank())
                .count();
        long optionGap = questions.stream().filter(q -> SplitQuality.hasOptionGap(q.getStemMd())).count();
        long dupOrder = questions.size()
                - questions.stream().map(Question::getOrderIndex).distinct().count();
        long lowConfidence = questions.stream()
                .filter(q -> q.getSplitConfidence() != null
                        && q.getSplitConfidence().compareTo(LOW_CONFIDENCE) < 0)
                .count();
        boolean countOk = page.getQuestionCount() != null && page.getQuestionCount() == questions.size();
        log.info("split_quality pageId={} count={} countMatched={} emptyStem={} optionGap={} dupOrder={} lowConfidence={}",
                page.getId(), questions.size(), countOk, emptyStem, optionGap, dupOrder, lowConfidence);
    }

    /** 选项字母必须从 A 起连续（A,B,C…）；只有 1 个或没有字母视为不适用，不算缺陷。 */
    private JsonNode jsonOrEmpty(String json) {
        try {
            JsonNode node = json == null || json.isBlank() ? null : objectMapper.readTree(json);
            return node == null ? objectMapper.createArrayNode() : node;
        } catch (Exception e) {
            return objectMapper.createArrayNode();
        }
    }

    private PageResponse toPageResponse(Page page, List<Question> questions) {
        List<QuestionSummary> summaries = new ArrayList<>();
        for (Question question : questions) {
            summaries.add(new QuestionSummary(question.getId(), question.getOrderIndex(), question.getSubject(),
                    question.getStemMd(), jsonOrEmpty(question.getStemBlocks()),
                    question.getSplitConfidence(), jsonOrNull(question.getSplitBbox()), question.getSolveState(),
                    question.getShortAnswer()));
        }
        return new PageResponse(page.getId(), page.getStatus(), page.getSource(), page.getImageWidth(),
                page.getImageHeight(), page.getQuestionCount(), page.getDetectNote(), summaries);
    }

    private CreatePageResponse toCreateResponse(Page page, List<Question> questions, boolean replayed) {
        PageResponse base = toPageResponse(page, questions);
        return new CreatePageResponse(base.pageId(), base.status(), base.source(), base.imageWidth(),
                base.imageHeight(), base.questionCount(), base.detectNote(), base.questions(), replayed);
    }

    private QuestionResponse toQuestionResponse(Question question) {
        Session latest = sessionMapper.selectOne(Wrappers.<Session>lambdaQuery()
                .eq(Session::getQuestionId, question.getId())
                .orderByDesc(Session::getId)
                .last("limit 1"));
        return new QuestionResponse(question.getId(), question.getPageId(), question.getOrderIndex(),
                question.getSubject(), question.getStemMd(), jsonOrEmpty(question.getStemBlocks()),
                question.getSolveState(), question.getErrorMessage(), question.getCreateSource(),
                jsonOrEmpty(question.getMergedFrom()),
                latest == null ? null : latest.getId(), null, question.getCreatedAt(),
                question.getShortAnswer());
    }
}
