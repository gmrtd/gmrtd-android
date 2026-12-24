import com.vanniktech.maven.publish.AndroidSingleVariantLibrary
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.SourcesJar
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.inject.Inject

plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.maven.publish)
}

val gmrtdCoreVersion: String = providers.gradleProperty("gmrtdCoreVersion").get()
val gmrtdCoreSha256: String = providers.gradleProperty("gmrtdCoreSha256").get()
group = "io.github.gmrtd"
version = providers.gradleProperty("VERSION_NAME").get()

android {
    namespace = "io.github.gmrtd.android"
    compileSdk = 37
    resourcePrefix = "gmrtd_"

    defaultConfig {
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
        buildConfigField("String", "VERSION_NAME", "\"$version\"")
        buildConfigField("String", "GMRTD_CORE_VERSION", "\"$gmrtdCoreVersion\"")
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Ship gmrtd's libraries exactly as released. Whether they were stripped would otherwise
    // depend on which NDK the machine building this AAR has; an app's own build strips them.
    packaging {
        jniLibs {
            keepDebugSymbols += "**/libgojni.so"
        }
    }

}

// Releases are published to Maven Central by release-please.yml, signed with the key in its
// `maven-central` environment. Without signing credentials (`signingInMemoryKey`), the build
// still publishes unsigned, so `./gradlew :gmrtd:publishToMavenLocal` works on any machine.
mavenPublishing {
    publishToMavenCentral()
    if (providers.gradleProperty("signingInMemoryKey").isPresent) {
        signAllPublications()
    }
    coordinates("io.github.gmrtd", "gmrtd-android", version.toString())
    // The javadoc jar is empty, as Maven Central allows: the API is documented in the sources jar
    // and the README.
    configure(
        AndroidSingleVariantLibrary(
            javadocJar = JavadocJar.Empty(),
            sourcesJar = SourcesJar.Sources(),
            variant = "release",
        ),
    )
    pom {
        name = "gmrtd-android"
        description = "Android library for reading and verifying ICAO 9303 electronic travel documents over NFC, built on gmrtd."
        inceptionYear = "2026"
        url = "https://github.com/gmrtd/gmrtd-android"
        licenses {
            license {
                name = "MIT License"
                url = "https://opensource.org/licenses/MIT"
                distribution = "repo"
            }
        }
        developers {
            developer {
                id = "gmrtd"
                name = "gmrtd"
                url = "https://github.com/gmrtd"
            }
        }
        scm {
            url = "https://github.com/gmrtd/gmrtd-android"
            connection = "scm:git:https://github.com/gmrtd/gmrtd-android.git"
            developerConnection = "scm:git:ssh://git@github.com/gmrtd/gmrtd-android.git"
        }
        issueManagement {
            system = "GitHub"
            url = "https://github.com/gmrtd/gmrtd-android/issues"
        }
    }
}

kotlin {
    explicitApi()
}

/**
 * Unpacks gmrtd's release AAR into its Java binding (classes.jar) and native libraries, after
 * checking the AAR's SHA-256. AGP can't embed one AAR in another, so this library packages the
 * pieces as a local jar and generated jniLibs instead.
 */
abstract class UnpackGmrtdCore : DefaultTask() {
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val aar: ConfigurableFileCollection

    @get:Input
    abstract val expectedSha256: Property<String>

    @get:OutputDirectory
    abstract val classesDir: DirectoryProperty

    @get:OutputDirectory
    abstract val jniLibsDir: DirectoryProperty

    @get:Inject
    abstract val archives: ArchiveOperations

    @get:Inject
    abstract val fileSystem: FileSystemOperations

    @TaskAction
    fun unpack() {
        val aarFile = aar.singleFile
        val actualSha256 = MessageDigest.getInstance("SHA-256").digest(aarFile.readBytes())
            .joinToString("") { "%02x".format(it) }
        if (actualSha256 != expectedSha256.get()) {
            throw GradleException(
                "${aarFile.name} has SHA-256 $actualSha256, but gmrtdCoreSha256 in gradle.properties is ${expectedSha256.get()}",
            )
        }
        fileSystem.sync {
            from(archives.zipTree(aarFile)) { include("classes.jar") }
            into(classesDir)
        }
        fileSystem.sync {
            from(archives.zipTree(aarFile)) {
                include("jni/**")
                eachFile { relativePath = RelativePath(true, *relativePath.segments.drop(1).toTypedArray()) }
            }
            includeEmptyDirs = false
            into(jniLibsDir)
        }
        jniLibsDir.get().asFileTree.matching { include("arm64-v8a/*.so", "x86_64/*.so") }.forEach(::check16KbAligned)
    }

    // Google Play requires 16 KB-aligned LOAD segments in 64-bit native libraries. gmrtd.aar meets
    // that through its build's NDK default rather than an explicit flag, so a regression would
    // otherwise only surface when an app is uploaded.
    private fun check16KbAligned(library: File) {
        RandomAccessFile(library, "r").use { file ->
            val header = ByteArray(ELF64_HEADER_SIZE).also(file::readFully)
            val elf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            if (elf.getInt(0) != ELF_MAGIC || header[EI_CLASS] != ELFCLASS64) {
                throw GradleException("${library.path} isn't a 64-bit ELF library")
            }
            val headerOffset = elf.getLong(E_PHOFF)
            val headerSize = elf.getShort(E_PHENTSIZE).toInt() and 0xffff
            val headerCount = elf.getShort(E_PHNUM).toInt() and 0xffff
            val entry = ByteArray(headerSize)
            for (index in 0 until headerCount) {
                file.seek(headerOffset + index.toLong() * headerSize)
                file.readFully(entry)
                val segment = ByteBuffer.wrap(entry).order(ByteOrder.LITTLE_ENDIAN)
                val alignment = segment.getLong(P_ALIGN)
                if (segment.getInt(0) == PT_LOAD && alignment < PAGE_16KB) {
                    throw GradleException("${library.path} has a LOAD segment aligned to $alignment bytes, not 16 KB")
                }
            }
        }
    }

    private companion object {
        const val ELF64_HEADER_SIZE = 64
        const val ELF_MAGIC = 0x464c457f
        const val EI_CLASS = 4
        const val ELFCLASS64: Byte = 2
        const val E_PHOFF = 0x20
        const val E_PHENTSIZE = 0x36
        const val E_PHNUM = 0x38
        const val PT_LOAD = 1
        const val P_ALIGN = 0x30
        const val PAGE_16KB = 16384L
    }
}

val gmrtdCore: Configuration = configurations.create("gmrtdCore") {
    isCanBeConsumed = false
    isTransitive = false
}

val unpackGmrtdCore = tasks.register<UnpackGmrtdCore>("unpackGmrtdCore") {
    aar.from(gmrtdCore)
    expectedSha256 = gmrtdCoreSha256
    classesDir = layout.buildDirectory.dir("gmrtd-core/classes")
    jniLibsDir = layout.buildDirectory.dir("gmrtd-core/jniLibs")
}

androidComponents {
    onVariants { variant ->
        variant.sources.jniLibs?.addGeneratedSourceDirectory(unpackGmrtdCore, UnpackGmrtdCore::jniLibsDir)
    }
}

dependencies {
    gmrtdCore("gmrtd-release:gmrtd:$gmrtdCoreVersion@aar")
    implementation(files(unpackGmrtdCore.flatMap { it.classesDir.file("classes.jar") }))

    api(libs.androidx.annotation)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)

    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
}
