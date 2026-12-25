package app.pdfly.core.designsystem

import androidx.annotation.StringRes

enum class ToolGroup(@StringRes val title: Int) {
    ASSEMBLE(R.string.group_assemble), PAGES(R.string.group_pages), CONTENT(R.string.group_content), CONVERT(R.string.group_convert), SECURE(R.string.group_secure),
}

enum class Tool(val group: ToolGroup, @StringRes val title: Int, @StringRes val detail: Int, val many: Boolean = true, val images: Boolean = false) {
    MERGE(ToolGroup.ASSEMBLE, R.string.tool_merge, R.string.tool_merge_d),
    SPLIT(ToolGroup.ASSEMBLE, R.string.tool_split, R.string.tool_split_d),
    ORGANIZE(ToolGroup.ASSEMBLE, R.string.tool_organize, R.string.tool_organize_d, many = false),
    INTERLEAVE(ToolGroup.ASSEMBLE, R.string.tool_interleave, R.string.tool_interleave_d),
    WORKFLOW(ToolGroup.ASSEMBLE, R.string.tool_workflow, R.string.tool_workflow_d),
    COMPRESS(ToolGroup.CONVERT, R.string.tool_compress, R.string.tool_compress_d),
    IMAGES(ToolGroup.CONVERT, R.string.tool_images, R.string.tool_images_d, images = true),
    OCR(ToolGroup.CONVERT, R.string.tool_ocr, R.string.tool_ocr_d),
    JPEG(ToolGroup.CONVERT, R.string.tool_jpeg, R.string.tool_jpeg_d),
    DOCX(ToolGroup.CONVERT, R.string.tool_docx, R.string.tool_docx_d),
    ZIP(ToolGroup.CONVERT, R.string.tool_zip, R.string.tool_zip_d),
    SIGN(ToolGroup.CONTENT, R.string.tool_sign, R.string.tool_sign_d, many = false),
    WATERMARK(ToolGroup.CONTENT, R.string.tool_watermark, R.string.tool_watermark_d),
    NUMBERS(ToolGroup.CONTENT, R.string.tool_numbers, R.string.tool_numbers_d),
    METADATA(ToolGroup.CONTENT, R.string.tool_metadata, R.string.tool_metadata_d),
    ROTATE(ToolGroup.PAGES, R.string.tool_rotate, R.string.tool_rotate_d),
    CROP(ToolGroup.PAGES, R.string.tool_crop, R.string.tool_crop_d, many = false),
    RESIZE(ToolGroup.PAGES, R.string.tool_resize, R.string.tool_resize_d),
    NUP(ToolGroup.PAGES, R.string.tool_nup, R.string.tool_nup_d),
    MIRROR(ToolGroup.PAGES, R.string.tool_mirror, R.string.tool_mirror_d),
    PROTECT(ToolGroup.SECURE, R.string.tool_protect, R.string.tool_protect_d),
    UNLOCK(ToolGroup.SECURE, R.string.tool_unlock, R.string.tool_unlock_d),
    REDACT(ToolGroup.SECURE, R.string.tool_redact, R.string.tool_redact_d, many = false),
}
