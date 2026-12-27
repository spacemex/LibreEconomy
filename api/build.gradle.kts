import com.vanniktech.maven.publish.JavaLibrary
import com.vanniktech.maven.publish.JavadocJar
import com.vanniktech.maven.publish.SourcesJar

plugins {
    `java-library`
    id("com.vanniktech.maven.publish") version "0.37.0"
}

group = "io.github.spacemex"
version = providers.gradleProperty("plugin_version").get()

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }

    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

extensions.configure<BasePluginExtension> {
    archivesName.set("libreeconomy-api")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

tasks.withType<Javadoc>().configureEach {
    options.encoding = "UTF-8"
}

tasks.withType<Jar>().configureEach {
    from(rootProject.file("LICENSE")) {
        into("META-INF")
    }
}

mavenPublishing {
    publishToMavenCentral(automaticRelease = false)
    signAllPublications()

    configure(
        JavaLibrary(
            javadocJar = JavadocJar.Javadoc(),
            sourcesJar = SourcesJar.Sources()
        )
    )

    coordinates(
        project.group.toString(),
        "libreeconomy-api",
        project.version.toString()
    )

    pom {
        name.set("LibreEconomy API")
        description.set("Native developer API for the LibreEconomy Minecraft economy plugin.")

        url.set("https://github.com/spacemex/LibreEconomy")

        licenses {
            license {
                name.set("MIT License")
                url.set("https://opensource.org/license/MIT")
            }
        }

        developers {
            developer {
                id.set("spacemex")
                name.set("Space_Mex")
                url.set("https://github.com/spacemex")
            }
        }

        scm {
            url.set("https://github.com/spacemex/LibreEconomy")

            connection.set("scm:git:https://github.com/spacemex/LibreEconomy.git")

            developerConnection.set("scm:git:ssh://git@github.com/spacemex/LibreEconomy.git")
        }
    }
}