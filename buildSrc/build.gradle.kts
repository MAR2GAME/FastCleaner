plugins { java }

dependencies {
    compileOnly(gradleApi())
    implementation("com.android.tools.build:gradle-api:${libs.versions.agp.get()}")
    implementation("org.ow2.asm:asm:9.7.1")
}
