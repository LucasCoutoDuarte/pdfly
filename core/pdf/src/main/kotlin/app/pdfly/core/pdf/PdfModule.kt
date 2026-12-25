package app.pdfly.core.pdf

import app.pdfly.core.domain.ToolOperation
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet

@Module
@InstallIn(SingletonComponent::class)
internal interface PdfModule {
    @Binds fun rasterizer(it: AndroidPageRasterizer): PageRasterizer
    @Binds @IntoSet fun images(it: ImagesOperation): ToolOperation<*>
    @Binds @IntoSet fun op1(it: CompressOperation): ToolOperation<*>
    @Binds @IntoSet fun op2(it: CropOperation): ToolOperation<*>
    @Binds @IntoSet fun op3(it: DocxOperation): ToolOperation<*>
    @Binds @IntoSet fun op4(it: InterleaveOperation): ToolOperation<*>
    @Binds @IntoSet fun op5(it: JpegOperation): ToolOperation<*>
    @Binds @IntoSet fun op6(it: MergeOperation): ToolOperation<*>
    @Binds @IntoSet fun op7(it: MetadataOperation): ToolOperation<*>
    @Binds @IntoSet fun op8(it: MirrorOperation): ToolOperation<*>
    @Binds @IntoSet fun op9(it: NUpOperation): ToolOperation<*>
    @Binds @IntoSet fun op10(it: OcrOperation): ToolOperation<*>
    @Binds @IntoSet fun op11(it: OrganizeOperation): ToolOperation<*>
    @Binds @IntoSet fun op12(it: PageNumbersOperation): ToolOperation<*>
    @Binds @IntoSet fun op13(it: ProtectOperation): ToolOperation<*>
    @Binds @IntoSet fun op14(it: RedactOperation): ToolOperation<*>
    @Binds @IntoSet fun op15(it: ResizeOperation): ToolOperation<*>
    @Binds @IntoSet fun op16(it: RotateOperation): ToolOperation<*>
    @Binds @IntoSet fun op17(it: SplitOperation): ToolOperation<*>
    @Binds @IntoSet fun op18(it: StampOperation): ToolOperation<*>
    @Binds @IntoSet fun op19(it: UnlockOperation): ToolOperation<*>
    @Binds @IntoSet fun op20(it: WatermarkOperation): ToolOperation<*>
    @Binds @IntoSet fun op21(it: ZipOperation): ToolOperation<*>

}
