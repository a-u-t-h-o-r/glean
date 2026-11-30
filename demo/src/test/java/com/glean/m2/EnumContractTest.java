package com.glean.m2;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import com.glean.controller.MetaController;
import com.glean.domain.dto.SubjectOptionResponse;
import com.glean.service.SubjectOptionService;

/**
 * A130（api-spec v1.34 §5.9）：{@code GET /api/meta/enums} 的枚举数组必须与契约 §4.1 逐字一致。
 *
 * <p>做法：直接从 {@code docs/api-spec.md} 的 §4.1 表格解析期望集合，再与控制器输出逐一比对；
 * 契约文件读不到（例如 CI 没挂 {@code docs/}）时**跳过而不是失败**。</p>
 *
 * <p>{@code gateRule} 不在 §4.1 表格里（它在 §3.7 的 {@code gate_report} 行与 §5.9 的说明里给出十值），
 * 因此单独从「十个取值」那句解析，见 {@link #parseGateRules(List)}。</p>
 */
class EnumContractTest {

    private static final Pattern TABLE_ROW = Pattern.compile("^\\|\\s*`([A-Za-z]+)`\\s*\\|(.+?)\\|.*$");
    private static final Pattern BACKTICKED = Pattern.compile("`([^`]+)`");
    private static final Pattern LITERAL = Pattern.compile("^[A-Za-z][A-Za-z0-9_]*$|^\\d$");

    @Test
    void enumsMatchContractSection41() throws IOException {
        Path spec = locateSpec();
        Assumptions.assumeTrue(spec != null, "缺少 docs/api-spec.md，跳过契约比对（CI 环境）");

        List<String> lines = Files.readAllLines(spec, StandardCharsets.UTF_8);
        Map<String, List<String>> expected = parseSection41(lines);
        assumeParsed(expected);

        Map<String, Object> actual = newController().enums();

        // 1) §4.1 里出现、且 /enums 也暴露的枚举：必须逐字一致
        int compared = 0;
        for (Map.Entry<String, List<String>> entry : expected.entrySet()) {
            Object raw = actual.get(entry.getKey());
            if (!(raw instanceof List<?> values)) {
                continue; // mastery / relation 等不在 /enums 里，跳过
            }
            compared++;
            assertThat(strings(values))
                    .as("枚举 %s 必须与 api-spec §4.1 逐字一致", entry.getKey())
                    .containsExactlyElementsOf(entry.getValue());
        }
        assertThat(compared).as("至少要比对到 solveState/pageStatus 等几个枚举").isGreaterThanOrEqualTo(5);

        // 2) A130 的两个重点：solveState 六值（含 invalid）、gateRule 八值
        assertThat(actual.get("solveState")).asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST)
                .hasSize(6).contains("invalid");
        assertThat(strings(asList(actual.get("gateRule")))).containsExactlyElementsOf(parseGateRules(lines));
    }

    // ------------------------------------------------------------------ 契约解析

    private static Path locateSpec() {
        Path dir = Paths.get(System.getProperty("user.dir")).toAbsolutePath();
        for (int i = 0; i < 6 && dir != null; i++) {
            Path candidate = dir.resolve("docs").resolve("api-spec.md");
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
            dir = dir.getParent();
        }
        return null;
    }

    private static Map<String, List<String>> parseSection41(List<String> lines) {
        Map<String, List<String>> expected = new LinkedHashMap<>();
        boolean inSection = false;
        for (String line : lines) {
            if (line.startsWith("### 4.1")) {
                inSection = true;
                continue;
            }
            if (inSection && line.startsWith("### 4.2")) {
                break;
            }
            if (!inSection) {
                continue;
            }
            Matcher row = TABLE_ROW.matcher(line.trim());
            if (!row.matches()) {
                continue;
            }
            String enumName = row.group(1);
            List<String> values = new ArrayList<>();
            Matcher token = BACKTICKED.matcher(row.group(2));
            while (token.find()) {
                String value = token.group(1).trim();
                // 过滤掉说明性反引号（字段名 / 枚举名 / 带空格的短语）
                if (LITERAL.matcher(value).matches() && !value.equals(enumName)) {
                    values.add(value);
                }
            }
            if (!values.isEmpty()) {
                expected.put(enumName, dedupe(values));
            }
        }
        return expected;
    }

    /** §3.7 的 `gate_report.rule` 十值：常驻 4 + 可选 6（v1.38 增 `finalAnswerWellFormed` / `answerBodyConsistency`）。 */
    private static List<String> parseGateRules(List<String> lines) {
        for (String line : lines) {
            if (!line.contains("十个取值")) {
                continue;
            }
            int start = line.indexOf("十个取值");
            String tail = line.substring(start);
            List<String> values = new ArrayList<>();
            Matcher token = BACKTICKED.matcher(tail);
            while (token.find() && values.size() < 10) {
                String value = token.group(1).trim();
                if (LITERAL.matcher(value).matches()) {
                    values.add(value);
                }
            }
            if (values.size() == 10) {
                return dedupe(values);
            }
        }
        throw new IllegalStateException("api-spec.md 里没找到 gate_report.rule 的「十个取值」说明");
    }

    private static void assumeParsed(Map<String, List<String>> expected) {
        Assumptions.assumeTrue(expected.size() >= 5, "§4.1 表格未解析出足够枚举，跳过");
        Assumptions.assumeTrue(expected.containsKey("solveState"), "§4.1 未解析到 solveState，跳过");
    }

    // ------------------------------------------------------------------ 装配

    /** 用桩替换词表服务：本用例只验证静态枚举，不碰数据库。 */
    private static MetaController newController() {
        SubjectOptionService stub = new SubjectOptionService(null, null) {
            @Override
            public List<SubjectOptionResponse> activeSubjects() {
                return List.of(new SubjectOptionResponse("MATH", "数学", 40, 10),
                        new SubjectOptionResponse("NETWORK", "计算机网络", 0, 20));
            }
        };
        return new MetaController(stub);
    }

    private static List<Object> asList(Object value) {
        return value instanceof List<?> list ? new ArrayList<>(list) : List.of();
    }

    private static List<String> strings(List<?> values) {
        List<String> out = new ArrayList<>(values.size());
        for (Object value : values) {
            out.add(String.valueOf(value));
        }
        return out;
    }

    private static List<String> dedupe(List<String> values) {
        Set<String> set = new LinkedHashSet<>(values);
        return new ArrayList<>(set);
    }
}
