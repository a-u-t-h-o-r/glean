package com.glean.domain.entity;

import java.time.OffsetDateTime;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;

import lombok.Data;

@Data
@TableName("page")
public class Page {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long userId;

    /** parsed | needs_review */
    private String status;

    /** PASTE | UPLOAD | CAPTURE */
    private String source;

    private String imagePath;

    private Integer imageWidth;

    private Integer imageHeight;

    private Integer imageBytes;

    private Integer questionCount;

    private String ocrText;

    private String detectNote;

    private OffsetDateTime createdAt;

    private OffsetDateTime deletedAt;
}
