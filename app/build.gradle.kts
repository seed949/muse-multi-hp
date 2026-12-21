plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.dorry.multimuse"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.dorry.multimuse"
        minSdk = 28
        targetSdk = 35
        versionCode = 36
        versionName = "0.17.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
        val pngBytes = java.util.Base64.getMimeDecoder()
            .decode(sourceB64.readText())
        val master = javax.imageio.ImageIO.read(java.io.ByteArrayInputStream(pngBytes))
        // Crop maskot: x mulai 9,25%, sisi 81,5% dari gambar sumber.
        val side = (master.width * 0.815).toInt()
        val crop = master.getSubimage((master.width * 0.0925).toInt(), 0, side, side)
        // Komposisi foreground adaptive 1024px.
        val canvas = 1024
        val composed = java.awt.image.BufferedImage(
            canvas, canvas, java.awt.image.BufferedImage.TYPE_INT_RGB
        )
        val bg = java.awt.Color(0x36, 0x0E, 0x31)
        val g0 = composed.createGraphics()
        g0.color = bg
        g0.fillRect(0, 0, canvas, canvas)
        g0.dispose()
        val n = (canvas * 0.68).toInt()
        val scaled = java.awt.image.BufferedImage(
            n, n, java.awt.image.BufferedImage.TYPE_INT_RGB
        )
        val g1 = scaled.createGraphics()
        g1.setRenderingHint(
            java.awt.RenderingHints.KEY_INTERPOLATION,
            java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC
        )
        g1.drawImage(crop, 0, 0, n, n, null)
        g1.dispose()
        val off = (canvas - n) / 2
        for (y in 0 until n) {
            for (x in 0 until n) {
                val d = maxOf(
                    kotlin.math.abs(x - n / 2), kotlin.math.abs(y - n / 2)
                ).toDouble() / (n / 2)
                val a = when {
                    d < 0.78 -> 1.0
                    d >= 1.0 -> 0.0
                    else -> 1.0 - (d - 0.78) / 0.22
                }
                if (a <= 0.0) continue
                val fg = java.awt.Color(scaled.getRGB(x, y))
                val r = (fg.red * a + bg.red * (1 - a)).toInt()
                val gg = (fg.green * a + bg.green * (1 - a)).toInt()
                val b = (fg.blue * a + bg.blue * (1 - a)).toInt()
                composed.setRGB(off + x, off + y, java.awt.Color(r, gg, b).rgb)
            }
        }
        // Legacy: viewport tengah 72/108 dari komposisi yang sama.
        val view = (canvas * 72 / 108)
        val legacy = composed.getSubimage((canvas - view) / 2, (canvas - view) / 2, view, view)
        fun resize(src: java.awt.image.BufferedImage, size: Int, round: Boolean): java.awt.image.BufferedImage {
            val ss = if (round) 4 else 1
            val big = java.awt.image.BufferedImage(
                size * ss, size * ss, java.awt.image.BufferedImage.TYPE_INT_ARGB
            )
            val g = big.createGraphics()
            g.setRenderingHint(
                java.awt.RenderingHints.KEY_INTERPOLATION,
                java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC
            )
            if (round) {
                g.clip = java.awt.geom.Ellipse2D.Double(
                    0.0, 0.0, (size * ss).toDouble(), (size * ss).toDouble()
                )
            }
            g.drawImage(src, 0, 0, size * ss, size * ss, null)
            g.dispose()
            if (ss == 1) return big
            val out = java.awt.image.BufferedImage(
                size, size, java.awt.image.BufferedImage.TYPE_INT_ARGB
            )
            val g2 = out.createGraphics()
            g2.setRenderingHint(
                java.awt.RenderingHints.KEY_INTERPOLATION,
                java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC
            )
            g2.drawImage(big, 0, 0, size, size, null)
            g2.dispose()
            return out
        }
        val densities = mapOf(
            "mdpi" to 1.0, "hdpi" to 1.5, "xhdpi" to 2.0,
            "xxhdpi" to 3.0, "xxxhdpi" to 4.0
        )
        for ((name, factor) in densities) {
            val dir = java.io.File(resDir, "mipmap-$name")
            dir.mkdirs()
            javax.imageio.ImageIO.write(
                resize(legacy, (48 * factor).toInt(), false),
                "png", java.io.File(dir, "ic_launcher.png")
            )
            javax.imageio.ImageIO.write(
                resize(legacy, (48 * factor).toInt(), true),
                "png", java.io.File(dir, "ic_launcher_round.png")
            )
            javax.imageio.ImageIO.write(
                resize(composed, (108 * factor).toInt(), false),
                "png", java.io.File(dir, "ic_launcher_foreground.png")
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
