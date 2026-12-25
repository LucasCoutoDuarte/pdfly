# JPEG 2000 support is optional in PDFBox and is not included.
-dontwarn com.gemalto.jp2.**
# PDFBox creates these by name.
-keep class com.tom_roush.pdfbox.pdmodel.encryption.** { *; }
