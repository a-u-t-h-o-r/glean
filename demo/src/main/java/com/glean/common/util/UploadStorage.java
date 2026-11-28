package com.glean.common.util;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;

import org.springframework.stereotype.Component;

import com.glean.config.GleanProperties;
import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;

/**
 * 图片落盘（backend-guide §5）：目录来自 glean.upload.dir，相对路径存 page.image_path。
 * 原图过期不靠列标记，靠文件是否存在（§13）。
 */
@Component
public class UploadStorage {

    private final Path root;

    public UploadStorage(GleanProperties props) {
        this.root = Path.of(props.getUpload().getDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new IllegalStateException("无法创建上传目录: " + root, e);
        }
    }

    /** 页面原图相对路径：{yyyyMM}/{pageId}.jpg。 */
    public String pagePath(Long pageId) {
        String month = java.time.YearMonth.now().toString().replace("-", "");
        return month + "/" + pageId + ".jpg";
    }

    /** 裁切图相对路径：crop/{questionId}.jpg。 */
    public String cropPath(Long questionId) {
        return "crop/" + questionId + ".jpg";
    }

    public void save(String relativePath, byte[] bytes) {
        Path target = resolve(relativePath);
        try {
            Files.createDirectories(target.getParent());
            Files.write(target, bytes, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
        } catch (IOException e) {
            throw GleanException.of(ErrorCode.INTERNAL_ERROR);
        }
    }

    /** 读原图；文件已过期清理 → GLEAN-2001 + details.expired=true。 */
    public byte[] read(String relativePath) {
        Path target = resolve(relativePath);
        if (relativePath == null || relativePath.isBlank() || !Files.exists(target)) {
            throw new GleanException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED, java.util.Map.of("expired", true));
        }
        try {
            return Files.readAllBytes(target);
        } catch (IOException e) {
            throw new GleanException(ErrorCode.IMAGE_FORMAT_UNSUPPORTED, java.util.Map.of("expired", true));
        }
    }

    public Path resolve(String relativePath) {
        return root.resolve(relativePath).normalize();
    }

    public boolean exists(String relativePath) {
        return relativePath != null && !relativePath.isBlank() && Files.exists(resolve(relativePath));
    }
}
