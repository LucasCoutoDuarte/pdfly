package app.pdfly.core.vision

import android.graphics.Bitmap
import app.pdfly.core.domain.OcrWord
import app.pdfly.core.pdf.TextRecognizer
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Reads Latin text with the model that ships inside the app, so it works offline. */
@Singleton
class MlKitRecognizer @Inject constructor() : TextRecognizer {
    private val client by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }

    override suspend fun read(bitmap: Bitmap): List<OcrWord> = suspendCancellableCoroutine { next ->
        client.process(InputImage.fromBitmap(bitmap, 0))
            .addOnSuccessListener { text ->
                next.resume(text.textBlocks.flatMap { it.lines }.flatMap { it.elements }.mapNotNull { word ->
                    word.boundingBox?.let { OcrWord(word.text, it.left.toFloat(), it.top.toFloat(), it.right.toFloat(), it.bottom.toFloat()) }
                })
            }
            .addOnFailureListener { next.resumeWithException(it) }
    }
}

@Module
@InstallIn(SingletonComponent::class)
internal interface VisionModule { @Binds fun recognizer(it: MlKitRecognizer): TextRecognizer }
