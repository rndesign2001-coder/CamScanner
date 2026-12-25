# Xato hisobotlarida qator raqamlari qolsin
-keepattributes SourceFile,LineNumberTable
-renamesourcefileattribute SourceFile

# PDFBox: resurslarni sinf nomi bo'yicha o'qiydi va ayrim sinflarni refleksiya bilan yaratadi
-keep class com.tom_roush.** { *; }
-dontwarn com.gemalto.jp2.**
-dontwarn org.bouncycastle.**

# Tesseract va Leptonica: C++ kod Java maydon va metodlariga nomi bilan murojaat qiladi
-keep class com.googlecode.tesseract.android.** { *; }
-keep class com.googlecode.leptonica.android.** { *; }
