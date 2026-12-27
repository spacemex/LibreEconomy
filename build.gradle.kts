plugins {
    java
}

val pluginVersion = providers.gradleProperty("plugin_version").get()
val minecraftVersion = providers.gradleProperty("minecraft_version").get()

group = "io.github.spacemex"
version = pluginVersion

repositories {
    mavenCentral()

    maven(url = uri("https://hub.spigotmc.org/nexus/content/repositories/snapshots/"))
    maven(url = uri("https://jitpack.io/"))
    maven(url = uri("https://repo.extendedclip.com/releases/"))
}

dependencies {
    implementation(project(":api"))

    compileOnly("org.spigotmc:spigot-api:$minecraftVersion-R0.1-SNAPSHOT")

    compileOnly("com.github.MilkBowl:VaultAPI:1.7.1")
    compileOnly("me.clip:placeholderapi:2.12.3")

    compileOnly("com.zaxxer:HikariCP:7.1.0")
    compileOnly("org.xerial:sqlite-jdbc:3.54.1.0")
    compileOnly("org.mariadb.jdbc:mariadb-java-client:4.0.0")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

tasks.processResources {
    val props = mapOf(
        "plugin_version" to pluginVersion,
        "minecraft_version" to minecraftVersion
    )

    inputs.properties(props)

    filesMatching("plugin.yml") {
        expand(props)
    }
}

extensions.configure<BasePluginExtension> {
    archivesName.set("LibreEconomy-$pluginVersion+$minecraftVersion")
}

extensions.configure<JavaPluginExtension> {
    withSourcesJar()

    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.withType<Javadoc>().configureEach {
    options.encoding = "UTF-8"
}

tasks.withType<AbstractArchiveTask>().configureEach {
    archiveVersion.set("")
}

tasks.withType<Jar>().configureEach {
    from(rootProject.file("LICENSE")) {
        into("META-INF")
    }
}

evaluationDependsOn(":api")

val apiMain = project(":api").extensions.getByType<SourceSetContainer>().named("main")

tasks.jar {
    dependsOn(":api:classes")
    from(apiMain.map { it.output })
}

tasks.named<Jar>("sourcesJar") {
    from(apiMain.map { it.allSource })
}

tasks.javadoc {
    source(apiMain.get().allJava)
}