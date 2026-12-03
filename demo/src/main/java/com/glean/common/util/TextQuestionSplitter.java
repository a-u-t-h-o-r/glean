package com.glean.common.util;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * todos-040 缺陷 B：纯文本建页的切题逻辑（从 {@code PageService} 抽出来，便于单测）。
 *
 * <p>规则：先按空行分块；<b>若某块以 ≥2 行选项标记开头，则并入上一块</b>（贴进来的题面常是
 * 「题干 → 空行 → 选项」，按空行切会把选项切成第 2 题，导致第 1 题判不出选择题、第 2 题必然失败）；
 * 然后若某块内部还有行首编号（{@code 1.} {@code 2、} {@code (3)} {@code 一、}）且编号从 1 起连续，
 * 再按编号切一层。切不动就整段作为一道题 —— 有内容就必须能解题，不因格式判失败。
 */
public final class TextQuestionSplitter {

    /** 选项行开头：`A.` / `A、` / `A．` / `A)` / `(A)` / `（A）`。 */
    private static final Pattern OPTION_LINE_START =
            Pattern.compile("^\\s*[(（]?\\s*[A-D]\\s*[)）.、．]");

    /** 行首编号（阿拉伯数字或中文数字）。 */
    private static final Pattern TEXT_NUMBERING =
            Pattern.compile("^\\s*(?:(\\d{1,2})[.、)）]|([一二三四五六七八九十]+)[、.])");

    private static final String CHINESE_ORDINALS = "一二三四五六七八九十";

    private TextQuestionSplitter() {
    }

    /**
     * 切题入口：返回每道题的原始文本（未做学科判定等后续处理）。
     *
     * @param text 用户粘贴的正文
     * @return 题目文本列表，顺序与正文一致；正文为空时返回空列表
     */
    public static List<String> split(String text) {
        if (text == null || text.isBlank()) {
            return new ArrayList<>();
        }
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        List<String> blocks = new ArrayList<>();
        for (String raw : normalized.split("\n\\s*\n+")) {
            String block = raw.trim();
            if (block.isEmpty()) {
                continue;
            }
            if (startsWithOptionBlock(block) && !blocks.isEmpty()) {
                int last = blocks.size() - 1;
                blocks.set(last, blocks.get(last) + "\n" + block);
            } else {
                blocks.add(block);
            }
        }
        List<String> pieces = new ArrayList<>();
        for (String block : blocks) {
            for (String piece : splitByNumbering(block)) {
                String stem = piece.trim();
                if (!stem.isEmpty()) {
                    pieces.add(stem);
                }
            }
        }
        return pieces;
    }

    /** 块的开头连续两行及以上都是选项行 → 这是上一题的选项块，不是新题。 */
    public static boolean startsWithOptionBlock(String block) {
        if (block == null || block.isBlank()) {
            return false;
        }
        int optionLines = 0;
        for (String line : block.split("\n")) {
            if (line.isBlank()) {
                continue;
            }
            if (OPTION_LINE_START.matcher(line).find()) {
                optionLines++;
                if (optionLines >= 2) {
                    return true;
                }
            } else {
                // 只有「开头连续是选项」才算选项块；一旦遇到非选项行就不再往下数。
                return false;
            }
        }
        return false;
    }

    /** 行首编号切分：编号必须在 1..n 连续出现（否则整块不切，避免把「1. 已知…」当成独立一题）。 */
    private static List<String> splitByNumbering(String block) {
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

    private static int textNumber(String arabic, String chinese) {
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
}
