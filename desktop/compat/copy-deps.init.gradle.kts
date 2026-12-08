allprojects {
    if (path == ":AndroidCompat") {
        tasks.register<Copy>("dantotsuCopyDeps") {
            dependsOn("jar")
            from(configurations.getByName("runtimeClasspath"))
            from(tasks.named("jar"))
            into(rootProject.layout.projectDirectory.dir("../libs"))
        }
    }
}
