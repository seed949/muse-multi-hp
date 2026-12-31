plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.dorry.multimuse"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.dorry.multimuse"
        minSdk = 28
        targetSdk = 35
        versionCode = 58
        versionName = "0.19.10"

        // v0.18.5 (ukuran): hanya ABI HP Android nyata. x86/x86_64
        // hanya untuk emulator; library native WireGuard untuk ABI itu
        // ikut membesarkan APK padahal tidak pernah dipakai di HP.
        // Dibuang supaya APK lebih kecil.
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }

        // v0.18.5 (ukuran): string aplikasi hanya Indonesia (values/)
        // dan Inggris bawaan library. Locale lain dari library
        // (biometrik dll.) tidak ikut masuk APK. "in" adalah kode lama
        // bahasa Indonesia yang dipakai resource Android/library.
        // (resourceConfigurations = bentuk modern resConfigs di AGP 8.)
        resourceConfigurations += listOf("in", "en")
    }

    buildTypes {
        release {
            // v0.18.5 (ukuran/kecepatan): R8 mengecilkan + mengaburkan
            // kode, shrinkResources membuang resource tak terpakai.
            // Aturan keep ada di proguard-rules.pro.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        // Library WireGuard memakai fitur Java 8+; desugaring wajib
        // menurut README resminya.
        isCoreLibraryDesugaringEnabled = true
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }
}

dependencies {
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    // Fase 2: FileProvider + ContextCompat (izin runtime kamera/mik/lokasi).
    implementation("androidx.core:core-ktx:1.13.1")
    // v2: kunci PIN / biometrik — BiometricPrompt (butuh FragmentActivity
    // untuk LockActivity; fragment-ktx menyediakannya tanpa AppCompat).
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.8.5")
    // v0.16.6: VPN WireGuard di dalam aplikasi (library resmi, Apache-2.0).
    implementation("com.wireguard.android:tunnel:1.0.20260102")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    testImplementation("junit:junit:4.13.2")
}


// v0.17.1: ikon final pilihan Seed (maskot biji di bulan sabit rose-gold
// memegang kunci, turunan maskot Seed3DS). PNG biner tidak bisa ikut
// snapshot-push konektor GitHub, jadi sumber logo disimpan sebagai teks
// base64 di assets/logo-multy-seed.png.b64 dan ikon semua densitas dibuat
// ulang di sini setiap build (CI maupun lokal) sebelum preBuild.
// Komposisi: crop persegi maskot (teks "Multy Seed" di bawah dibuang),
// diskalakan 68% di tengah latar plum #360E31 dengan tepi dibaurkan,
// supaya maskot + bulan utuh di zona aman adaptive icon (72/108dp)
// bentuk lingkaran maupun squircle. Logika sama dengan
// tools/generate-icons.py untuk regenerasi manual.
val generateLauncherIcons = tasks.register("generateLauncherIcons") {
    val sourceB64 = rootProject.file("assets/logo-multy-seed.png.b64")
    val resDir = layout.projectDirectory.dir("src/main/res").asFile
    inputs.file(sourceB64)
    outputs.dir(resDir)
    doLast {
        // java.awt tidak bisa dirujuk langsung dari skrip Kotlin DSL
        // Gradle (bentrok ekstensi "java" dan import-nya tidak
        // ter-resolve di CI), jadi AWT/ImageIO diakses lewat refleksi.
        fun cls(name: String): Class<*> = Class.forName(name)
        // Metode harus dicari di kelas publik pemiliknya (BufferedImage,
        // Graphics, Color), BUKAN di kelas runtime objeknya: objek
        // Graphics runtime-nya sun.java2d.SunGraphics2D dan metode
        // override seperti dispose/setColor/fillRect terdaftar dengan
        // declaring class sun.* yang tidak diekspor modul java.desktop,
        // jadi pencarian di javaClass gagal / ditolak aksesnya.
        // (Dibuktikan lokal dengan JDK 21 + file logo asli, 22 Des 2026.)
        fun Any.callOn(owner: Class<*>, name: String, vararg args: Any?): Any? {
            val m = owner.methods.first {
                it.name == name && it.parameterCount == args.size
            }
            return m.invoke(this, *args)
        }
        val graphicsCls = cls("java.awt.Graphics")
        val bufferedImageCls = cls("java.awt.image.BufferedImage")
        val typeRgb = bufferedImageCls.getField("TYPE_INT_RGB").getInt(null)
        val typeArgb = bufferedImageCls.getField("TYPE_INT_ARGB").getInt(null)
        fun newImage(w: Int, h: Int, type: Int): Any =
            bufferedImageCls
                .getConstructor(
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType,
                    Int::class.javaPrimitiveType
                )
                .newInstance(w, h, type)
        val colorCls = cls("java.awt.Color")
        fun newColor(r: Int, g: Int, b: Int): Any =
            colorCls.getConstructor(
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType
            ).newInstance(r, g, b)
        val hintsCls = cls("java.awt.RenderingHints")
        val hintKey = hintsCls.getField("KEY_INTERPOLATION").get(null)
        val hintValue = hintsCls.getField("VALUE_INTERPOLATION_BICUBIC").get(null)
        fun graphics(img: Any): Any = img.callOn(bufferedImageCls, "createGraphics")!!
        fun drawScaled(g: Any, src: Any, w: Int, h: Int) {
            val m = cls("java.awt.Graphics").getMethod(
                "drawImage", cls("java.awt.Image"),
                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType, Int::class.javaPrimitiveType,
                cls("java.awt.image.ImageObserver")
            )
            m.invoke(g, src, 0, 0, w, h, null)
        }
        fun setHint(g: Any) {
            val m = cls("java.awt.Graphics2D").getMethod(
                "setRenderingHint", cls("java.awt.RenderingHints\$Key"),
                Any::class.java
            )
            m.invoke(g, hintKey, hintValue)
        }
        val imageIoCls = cls("javax.imageio.ImageIO")
        fun writePng(img: Any, file: Any) {
            val m = imageIoCls.getMethod(
                "write", cls("java.awt.image.RenderedImage"),
                String::class.java, cls("java.io.File")
            )
            m.invoke(null, img, "png", file)
        }

        val decoder = cls("java.util.Base64")
            .getMethod("getMimeDecoder").invoke(null)
        val pngBytes = decoder.javaClass
            .getMethod("decode", String::class.java)
            .invoke(decoder, sourceB64.readText()) as ByteArray
        val byteStream = cls("java.io.ByteArrayInputStream")
            .getConstructor(ByteArray::class.java)
            .newInstance(pngBytes)
        val master: Any = imageIoCls
            .getMethod("read", cls("java.io.InputStream"))
            .invoke(null, byteStream)!!
        val masterWidth = master.callOn(bufferedImageCls, "getWidth") as Int
        // Crop maskot: x mulai 9,25%, sisi 81,5% dari gambar sumber.
        val side = (masterWidth * 0.815).toInt()
        val crop = master.callOn(bufferedImageCls,
            "getSubimage", (masterWidth * 0.0925).toInt(), 0, side, side
        )!!
        // Komposisi foreground adaptive 1024px.
        val canvas = 1024
        val composed = newImage(canvas, canvas, typeRgb)
        val bg = newColor(0x36, 0x0E, 0x31)
        val g0 = graphics(composed)
        g0.callOn(graphicsCls, "setColor", bg)
        g0.callOn(graphicsCls, "fillRect", 0, 0, canvas, canvas)
        g0.callOn(graphicsCls, "dispose")
        val n = (canvas * 0.68).toInt()
        val scaled = newImage(n, n, typeRgb)
        val g1 = graphics(scaled)
        setHint(g1)
        drawScaled(g1, crop, n, n)
        g1.callOn(graphicsCls, "dispose")
        val off = (canvas - n) / 2
        val bgR = bg.callOn(colorCls, "getRed") as Int
        val bgG = bg.callOn(colorCls, "getGreen") as Int
        val bgB = bg.callOn(colorCls, "getBlue") as Int
        // Piksel diambil/ditulis massal sekali jalan, bukan refleksi
        // per piksel (696x696 panggilan refleksi + scan metode tiap
        // panggilan itu lambat dan rapuh di CI).
        val intType = Int::class.javaPrimitiveType
        val bulkGet = bufferedImageCls.getMethod(
            "getRGB", intType, intType, intType, intType,
            IntArray::class.java, intType, intType
        )
        val bulkSet = bufferedImageCls.getMethod(
            "setRGB", intType, intType, intType, intType,
            IntArray::class.java, intType, intType
        )
        val srcPixels = IntArray(n * n)
        bulkGet.invoke(scaled, 0, 0, n, n, srcPixels, 0, n)
        val dstPixels = IntArray(canvas * canvas)
        bulkGet.invoke(composed, 0, 0, canvas, canvas, dstPixels, 0, canvas)
        for (y in 0 until n) {
            for (x in 0 until n) {
                val dx = x - n / 2
                val dy = y - n / 2
                val d = maxOf(
                    if (dx < 0) -dx else dx,
                    if (dy < 0) -dy else dy
                ).toDouble() / (n / 2)
                val a = when {
                    d < 0.78 -> 1.0
                    d >= 1.0 -> 0.0
                    else -> 1.0 - (d - 0.78) / 0.22
                }
                if (a <= 0.0) continue
                val rgb = srcPixels[y * n + x]
                val r = (((rgb shr 16) and 0xFF) * a + bgR * (1 - a)).toInt()
                val gg = (((rgb shr 8) and 0xFF) * a + bgG * (1 - a)).toInt()
                val b = ((rgb and 0xFF) * a + bgB * (1 - a)).toInt()
                dstPixels[(off + y) * canvas + (off + x)] =
                    (r shl 16) or (gg shl 8) or b
            }
        }
        bulkSet.invoke(composed, 0, 0, canvas, canvas, dstPixels, 0, canvas)
        // Legacy: viewport tengah 72/108 dari komposisi yang sama.
        val view = (canvas * 72 / 108)
        val legacy = composed.callOn(bufferedImageCls,
            "getSubimage", (canvas - view) / 2, (canvas - view) / 2, view, view
        )!!
        fun resize(src: Any, size: Int, round: Boolean): Any {
            val ss = if (round) 4 else 1
            val big = newImage(size * ss, size * ss, typeArgb)
            val g = graphics(big)
            setHint(g)
            if (round) {
                val ellipse = cls("java.awt.geom.Ellipse2D\$Double")
                    .getConstructor(
                        Double::class.javaPrimitiveType,
                        Double::class.javaPrimitiveType,
                        Double::class.javaPrimitiveType,
                        Double::class.javaPrimitiveType
                    )
                    .newInstance(
                        0.0, 0.0,
                        (size * ss).toDouble(), (size * ss).toDouble()
                    )
                cls("java.awt.Graphics")
                    .getMethod("setClip", cls("java.awt.Shape"))
                    .invoke(g, ellipse)
            }
            drawScaled(g, src, size * ss, size * ss)
            g.callOn(graphicsCls, "dispose")
            if (ss == 1) return big
            val out = newImage(size, size, typeArgb)
            val g2 = graphics(out)
            setHint(g2)
            drawScaled(g2, big, size, size)
            g2.callOn(graphicsCls, "dispose")
            return out
        }
        val densities = mapOf(
            "mdpi" to 1.0, "hdpi" to 1.5, "xhdpi" to 2.0,
            "xxhdpi" to 3.0, "xxxhdpi" to 4.0
        )
        for ((name, factor) in densities) {
            val dir = resDir.resolve("mipmap-$name")
            dir.mkdirs()
            writePng(
                resize(legacy, (48 * factor).toInt(), false),
                dir.resolve("ic_launcher.png")
            )
            writePng(
                resize(legacy, (48 * factor).toInt(), true),
                dir.resolve("ic_launcher_round.png")
            )
            writePng(
                resize(composed, (108 * factor).toInt(), false),
                dir.resolve("ic_launcher_foreground.png")
            )
        }
    }
}
tasks.named("preBuild") { dependsOn(generateLauncherIcons) }
// Ikon harus sudah tergenerate sebelum resource digabung/diproses,
// bukan hanya sebelum preBuild.
tasks.matching {
    (it.name.startsWith("merge") || it.name.startsWith("process")) &&
        it.name.endsWith("Resources")
}.configureEach { dependsOn(generateLauncherIcons) }
