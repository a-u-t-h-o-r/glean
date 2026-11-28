package com.glean.controller;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.glean.common.error.ErrorCode;
import com.glean.common.error.GleanException;
import com.glean.common.web.CurrentUser;
import com.glean.domain.dto.admin.PublicImportResponse;
import com.glean.service.PublicImportService;

import java.io.IOException;
import java.util.Map;

/** 公共库 CSV 导入（A110 预检 / A111 执行 / A112 回滚）。整个 /api/admin/** 已限定 hasRole('ADMIN')。 */
@RestController
@RequestMapping("/api/admin/public-questions/import")
public class AdminPublicImportController {

    private final PublicImportService importService;

    public AdminPublicImportController(PublicImportService importService) {
        this.importService = importService;
    }

    /** A110：上传即预检，不写公共库；只写审计表并返回逐行结论。 */
    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public PublicImportResponse preview(@RequestParam("file") MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED, Map.of("fields", Map.of("file", "文件必填")));
        }
        try {
            return importService.preview(CurrentUser.id(), file.getOriginalFilename(), file.getBytes());
        } catch (IOException e) {
            throw new GleanException(ErrorCode.INTERNAL_ERROR, Map.of("reason", "读取上传文件失败"));
        }
    }

    /** A111：执行已通过预检的批次（幂等：同 sha256 已在 applied 状态时直接返回旧批次）。 */
    @PostMapping
    public PublicImportResponse.ApplyResponse apply(@RequestBody(required = false) PublicImportResponse.ApplyRequest request) {
        if (request == null || request.batchId() == null) {
            throw new GleanException(ErrorCode.VALIDATION_FAILED, Map.of("fields", Map.of("batchId", "必填")));
        }
        return importService.apply(request.batchId());
    }

    /** A112：按批次回滚；超过 24 小时需 force=true。 */
    @PostMapping("/{batchId}/rollback")
    public PublicImportResponse.RollbackResponse rollback(@PathVariable long batchId,
            @RequestParam(defaultValue = "false") boolean force) {
        return importService.rollback(batchId, force);
    }
}
