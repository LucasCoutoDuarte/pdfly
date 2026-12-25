package app.pdfly

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.pdfly.core.designsystem.Tool
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class IncomingTest {
    private val context = ApplicationProvider.getApplicationContext<android.app.Application>()
    private val pdf = Uri.parse("content://whatsapp/1"); private val photo = Uri.parse("content://fotos/2")
    private fun Intent.read() = incoming { if (it == photo) "image/heic" else "application/pdf" }

    @Test fun `understands what other apps send`() {
        assertEquals(Incoming.Read(pdf), Intent(Intent.ACTION_VIEW, pdf).read())
        assertEquals(Incoming.Pdfs(listOf(pdf)), Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, pdf).read())
        assertEquals(Incoming.Images(listOf(photo, photo)), Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, arrayListOf(photo, photo)).read())
        assertEquals(Incoming.Open(Tool.MERGE), Intent("app.pdfly.action.TOOL").putExtra("tool", "MERGE").read())
        assertEquals(Incoming.Scan, Intent("app.pdfly.action.SCAN").read())
        assertNull(Intent("app.pdfly.action.TOOL").putExtra("tool", "NOPE").read()); assertNull(Intent(Intent.ACTION_MAIN).read())
    }

    @Test fun `refuses addresses of private files`() {
        val own = Uri.parse("file:///data/data/app.pdfly/files/signature.png")
        assertNull(Intent(Intent.ACTION_VIEW, own).read()); assertNull(Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, own).read())
    }

    @Test fun `is offered for pdfs and images, and never uses the network`() {
        fun offered(intent: Intent) = context.packageManager.queryIntentActivities(intent.setPackage(context.packageName), PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
        assertTrue(offered(Intent(Intent.ACTION_VIEW).setDataAndType(pdf, "application/pdf")))
        for (action in listOf(Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE)) for (type in listOf("application/pdf", "image/jpeg", "image/heic")) assertTrue("$action $type", offered(Intent(action).setType(type)))
        assertFalse(offered(Intent(Intent.ACTION_SEND).setType("text/plain")))
        val asked = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty()
        assertFalse(android.Manifest.permission.INTERNET in asked)
    }
}
