import kotlinx.validation.KotlinApiBuildTask
import kotlinx.validation.KotlinApiCompareTask

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.ai.pack) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.maven.publish) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.api.validator)
}

// The published library's public API is written down in each module's api/ folder, and `check` fails
// if the code no longer matches it. Run apiDump to accept a deliberate change.
apiValidation {
    ignoredProjects += listOf("app", "gemma_pack", "speech", "recite-sample")
}

// The validator doesn't notice Kotlin that is compiled by the Android plugin itself, as it is since
// AGP 9, so its tasks are set up by hand for the Android modules.
for (module in listOf(project(":recite-media3"), project(":recite-compose"))) {
    module.plugins.withId("com.android.library") {
        val written = module.layout.projectDirectory.file("api/${module.name}.api")
        val build = module.tasks.register<KotlinApiBuildTask>("apiBuild") {
            inputClassesDirs.from(module.tasks.named("compileReleaseKotlin"))
            outputApiFile = module.layout.buildDirectory.file("api/${module.name}.api")
            runtimeClasspath.from(module.configurations.named("bcv-rt-jvm-cp-resolver"))
        }
        val check = module.tasks.register<KotlinApiCompareTask>("apiCheck") {
            group = "verification"
            projectApiFile = written
            generatedApiFile = build.flatMap { it.outputApiFile }
        }
        module.tasks.register<Copy>("apiDump") {
            group = "other"
            from(build)
            into(written.asFile.parentFile)
        }
        module.tasks.named("check") { dependsOn(check) }
    }
}
