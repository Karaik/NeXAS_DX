"""Determine the production classpath from the versions in the project POM."""
from pathlib import Path
import xml.etree.ElementTree as ET


def runtime_jars(source: Path, repo: Path):
    # No test-scoped POI libraries, compiler plugins, or Lombok. JavaFX comes from the full JDK.
    settings = ET.parse(source / "pom.xml").find("{*}properties")
    groups = [
        ("cn.hutool", "hutool", ["hutool-core", "hutool-json"]),
        ("org.slf4j", "slf4j", ["slf4j-api"]),
        ("ch.qos.logback", "logback", ["logback-core", "logback-classic"]),
        ("com.fasterxml.jackson.core", "jackson", ["jackson-annotations", "jackson-core", "jackson-databind"]),
    ]
    for group, key, artifacts in groups:
        version = settings.findtext("{*}" + key + ".version")
        for artifact in artifacts:
            jar = repo / group.replace(".", "/") / artifact / version / f"{artifact}-{version}.jar"
            if not jar.is_file() or not jar.resolve().is_relative_to(repo):
                raise FileNotFoundError(jar)
            yield jar
