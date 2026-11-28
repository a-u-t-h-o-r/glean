package com.glean.ai;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;

/**
 * 提示词仓库（backend-guide §9）：prompts/split.md(P1)、solve.md(P2)、sediment.md(P4)、
 * followup.md(P3) 随包发布，每个进程只读一次。
 */
@Component
public class PromptRepository {

    private final String splitPrompt;
    private final String solvePrompt;
    private final String sedimentPrompt;
    private final String followupPrompt;
    private final String solvabilityPrompt;

    public PromptRepository() {
        this.splitPrompt = load("prompts/split.md");
        this.solvePrompt = load("prompts/solve.md");
        this.sedimentPrompt = load("prompts/sediment.md");
        this.followupPrompt = load("prompts/followup.md");
        this.solvabilityPrompt = load("prompts/solvability.md");
    }

    public String splitPrompt() {
        return splitPrompt;
    }

    public String solvePrompt() {
        return solvePrompt;
    }

    public String sedimentPrompt() {
        return sedimentPrompt;
    }

    public String followupPrompt() {
        return followupPrompt;
    }

    /** A56：可解性定向复核（prompts/solvability.md）。 */
    public String solvabilityPrompt() {
        return solvabilityPrompt;
    }

    private String load(String path) {
        ClassPathResource resource = new ClassPathResource(path);
        try (InputStream in = resource.getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException("提示词缺失: " + path, e);
        }
    }
}
