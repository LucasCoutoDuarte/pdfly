package app.pdfly.core.pdf

import app.pdfly.core.model.FracRect
import com.tom_roush.pdfbox.cos.*
import com.tom_roush.pdfbox.pdmodel.*
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import com.tom_roush.pdfbox.pdmodel.interactive.action.PDActionURI
import com.tom_roush.pdfbox.pdmodel.interactive.annotation.*
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.destination.PDPageDestination
import com.tom_roush.pdfbox.pdmodel.interactive.documentnavigation.outline.*
import com.tom_roush.pdfbox.util.Matrix

/** Displayed size, after /Rotate. */
internal val PDPage.shownWidth get() = if (rotation % 180 == 0) cropBox.width else cropBox.height
internal val PDPage.shownHeight get() = if (rotation % 180 == 0) cropBox.height else cropBox.width

/** Maps the page as displayed (origin bottom-left) to its user space. */
internal fun PDPage.shownToUser(): Matrix {
    val b = cropBox
    return when (((rotation % 360) + 360) % 360) {
        90 -> Matrix(0f, 1f, -1f, 0f, b.upperRightX, b.lowerLeftY)
        180 -> Matrix(-1f, 0f, 0f, -1f, b.upperRightX, b.upperRightY)
        270 -> Matrix(0f, -1f, 1f, 0f, b.lowerLeftX, b.upperRightY)
        else -> Matrix(1f, 0f, 0f, 1f, b.lowerLeftX, b.lowerLeftY)
    }
}

internal fun Matrix.box(x1: Float, y1: Float, x2: Float, y2: Float): PDRectangle {
    val points = listOf(x1 to y1, x2 to y1, x1 to y2, x2 to y2).map { (x, y) -> transformPoint(x, y) }
    val left = points.minOf { it.x }; val bottom = points.minOf { it.y }
    return PDRectangle(left, bottom, points.maxOf { it.x } - left, points.maxOf { it.y } - bottom)
}

internal fun PDPage.userBox(r: FracRect): PDRectangle = shownToUser().box(
    r.left * shownWidth, (1 - r.bottom) * shownHeight, r.right * shownWidth, (1 - r.top) * shownHeight,
)

/** Puts [matrix] around the existing content and moves the annotations with it. */
internal fun PDDocument.transformPage(page: PDPage, matrix: Matrix) {
    val v = matrix.values
    // PDF has no scientific notation, which is how Float prints values close to zero.
    val prefix = "q %.6f %.6f %.6f %.6f %.6f %.6f cm\n".format(java.util.Locale.ROOT, v[0][0], v[0][1], v[1][0], v[1][1], v[2][0], v[2][1])
    val contents = COSArray()
    contents.add(PDStream(this, prefix.byteInputStream(), COSName.FLATE_DECODE))
    when (val old = page.cosObject.getDictionaryObject(COSName.CONTENTS)) {
        is COSArray -> old.forEach { contents.add(it) }
        is COSStream -> contents.add(old)
    }
    contents.add(PDStream(this, "\nQ\n".byteInputStream(), COSName.FLATE_DECODE))
    page.cosObject.setItem(COSName.CONTENTS, contents)
    page.annotations.forEach { note ->
        note.rectangle?.let { note.rectangle = matrix.box(it.lowerLeftX, it.lowerLeftY, it.upperRightX, it.upperRightY) }
        (note.cosObject.getDictionaryObject(COSName.getPDFName("QuadPoints")) as? COSArray)?.let { quad ->
            val f = quad.toFloatArray()
            for (i in 0 until f.size - 1 step 2) matrix.transformPoint(f[i], f[i + 1]).let { f[i] = it.x; f[i + 1] = it.y }
            note.cosObject.setItem(COSName.getPDFName("QuadPoints"), COSArray().apply { setFloatArray(f) })
        }
    }
}

/** Copies inherited attributes down, so the page can leave its tree. */
internal fun PDPage.detach() {
    val resources = resources; val media = mediaBox; val crop = cropBox; val turn = rotation
    this.resources = resources ?: PDResources(); mediaBox = media; cropBox = crop; rotation = turn
}

/** Form fields become page content. A form without appearances is left as it was drawn. */
internal fun PDDocument.flattenForm() {
    val form = documentCatalog.acroForm ?: return
    if (!form.xfaIsDynamic()) form.flatten()
    documentCatalog.acroForm = null
}

/**
 * Imports a page without dragging the rest of its document along. Links between pages, form widgets and the
 * structure tree hold references to other pages, and saving would silently write those pages too.
 */
internal fun PDDocument.importClean(page: PDPage): PDPage {
    page.detach()
    val copy = importPage(page)
    copy.detach()
    for (key in listOf("StructParents", "B", "AA")) copy.cosObject.removeItem(COSName.getPDFName(key))
    copy.annotations = page.annotations.mapNotNull { note ->
        if (note is PDAnnotationWidget || note is PDAnnotationPopup) return@mapNotNull null
        if (note is PDAnnotationLink && note.action !is PDActionURI) return@mapNotNull null
        val dictionary = COSDictionary(note.cosObject)
        for (key in listOf("P", "Parent", "Popup", "IRT", "StructParent", "AA")) dictionary.removeItem(COSName.getPDFName(key))
        PDAnnotation.createAnnotation(dictionary)
    }
    return copy
}

/** Cuts bookmarks and links to pages that are gone; otherwise the removed pages stay inside the file. */
internal fun PDDocument.dropMissingTargets() {
    val alive = pages.map { it.cosObject }.toSet()
    fun walk(item: PDOutlineItem?) {
        var current = item
        while (current != null) {
            val target = runCatching { current.findDestinationPage(this) }.getOrNull()
            if (target != null && target.cosObject !in alive) {
                current.cosObject.removeItem(COSName.DEST); current.cosObject.removeItem(COSName.A)
            }
            current.cosObject.removeItem(COSName.getPDFName("SE"))
            walk(current.firstChild)
            current = current.nextSibling
        }
    }
    walk(documentCatalog.documentOutline?.firstChild)
    for (page in pages) page.annotations = page.annotations.filter { it !is PDAnnotationLink || it.action is PDActionURI }
    for (key in listOf("OpenAction", "Dests", "Names", "StructTreeRoot", "Threads", "PageLabels")) {
        documentCatalog.cosObject.removeItem(COSName.getPDFName(key))
    }
}
