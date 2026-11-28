package com.glean.service;

import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.common.util.UploadStorage;
import com.glean.domain.entity.Page;
import com.glean.domain.entity.Question;
import com.glean.mapper.PageMapper;
import com.glean.mapper.QuestionMapper;

/**
 * 图片下发（api-spec §5.9）：kind=page 取原图，kind=crop 取该题的裁切图。
 * 原图过期清理后文件不存在 → GLEAN-2001 + details.expired=true。
 */
@Service
public class FileService {

    private final PageMapper pageMapper;
    private final QuestionMapper questionMapper;
    private final UploadStorage storage;

    public FileService(PageMapper pageMapper, QuestionMapper questionMapper, UploadStorage storage) {
        this.pageMapper = pageMapper;
        this.questionMapper = questionMapper;
        this.storage = storage;
    }

    public record FilePayload(byte[] bytes, String contentType) {
    }

    @Transactional(readOnly = true)
    public FilePayload load(Long userId, String kind, Long id) {
        if ("page".equals(kind)) {
            Page page = pageMapper.selectById(id);
            if (page == null || page.getDeletedAt() != null) {
                throw GleanException.notFound();
            }
            if (!page.getUserId().equals(userId)) {
                throw GleanException.forbidden();
            }
            // v1.29：文本建页（source=PASTE、无配图）的页没有原图 —— 与「原图已过期」同一处置：
            // GLEAN-2001 + details.expired=true，前端按「无图可给」渲染，不会当成越权或不存在。
            if (page.getImagePath() == null || page.getImagePath().isBlank()) {
                throw new GleanException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED, Map.of("expired", true));
            }
            return payload(storage.read(page.getImagePath()));
        }
        if ("crop".equals(kind)) {
            Question question = questionMapper.selectById(id);
            if (question == null || question.getDeletedAt() != null) {
                throw GleanException.notFound();
            }
            if (!question.getUserId().equals(userId)) {
                throw GleanException.forbidden();
            }
            String path = storage.cropPath(question.getId());
            if (!storage.exists(path)) {
                throw new GleanException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED, Map.of("expired", true));
            }
            return payload(storage.read(path));
        }
        throw new GleanException(ErrorCode.VALIDATION_FAILED, Map.of("fields", Map.of("kind", "kind 只能是 page 或 crop")));
    }

    private FilePayload payload(byte[] bytes) {
        return new FilePayload(bytes, "image/jpeg");
    }
}
