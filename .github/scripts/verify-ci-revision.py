import subprocess
import sys
from pathlib import Path
from xml.etree import ElementTree
from zipfile import ZipFile

MAVEN_NS = {"m": "http://maven.apache.org/POM/4.0.0"}
RESOLVER = ".github/scripts/resolve-release-version.sh"
MAIN = "refs/heads/main"


def resolve(event, ref, version="", retain="false"):
    return subprocess.run(
        ["bash", RESOLVER, event, ref, version, retain],
        check=False, capture_output=True, text=True,
    )


def expect_release(event, ref, version, retain, expected):
    result = resolve(event, ref, version, retain)
    if result.returncode or result.stdout.strip() != expected:
        raise RuntimeError(f"Unexpected revision for {event}, {ref}, retain={retain}: {result.stderr}")


def expect_rejected(event, ref, version, retain):
    result = resolve(event, ref, version, retain)
    if not result.returncode:
        raise RuntimeError(f"Release guard accepted {event}, {ref}, retain={retain}, version={version!r}")


def flattened_model(path):
    return ElementTree.parse(path / "target" / ".flattened-pom.xml").getroot()


def verify_package(expected):
    source_pom = ElementTree.parse("pom.xml").getroot()
    modules = [Path(module.text) for module in source_pom.findall("m:modules/m:module", MAVEN_NS)]
    actual = flattened_model(Path(".")).findtext("m:version", namespaces=MAVEN_NS)
    if actual != expected:
        raise RuntimeError(f"Flattened root version is {actual!r}; expected {expected}")
    for module in modules:
        model = flattened_model(module)
        parent_version = model.findtext("m:parent/m:version", namespaces=MAVEN_NS)
        project_version = model.findtext("m:version", default=parent_version, namespaces=MAVEN_NS)
        if parent_version != expected or project_version != expected:
            raise RuntimeError(f"Flattened {module} uses versions {parent_version!r}, {project_version!r}; expected {expected}")

    executable = []
    for path in Path("pantrio-app/target").glob("pantrio-*.jar"):
        with ZipFile(path) as archive:
            entries = set(archive.namelist())
            if "BOOT-INF/classes/dev/mmatokovic/pantrio/PantrioApplication.class" not in entries:
                continue
            executable.append(path.name)
            for module in ("pantrio-domain", "pantrio-batch", "pantrio-liquibase"):
                if f"BOOT-INF/lib/{module}-{expected}.jar" not in entries:
                    raise RuntimeError(f"{path} does not contain {module} at {expected}")
            app_config = archive.read("BOOT-INF/classes/application.properties").decode().splitlines()
            if f"info.app.version={expected}" not in app_config:
                raise RuntimeError(f"{path} does not carry info.app.version={expected}")
    if executable != [f"pantrio-{expected}-exec.jar"]:
        raise RuntimeError(f"Expected one executable Pantrio JAR at {expected}; found {executable}")
    print(f"Verified the flattened reactor POMs and executable JAR at {expected}.")


def verify_guards():
    expect_release("push", MAIN, "", "", "")
    expect_release("pull_request", "refs/pull/42/merge", "", "", "")
    expect_release("workflow_dispatch", MAIN, "", "false", "")
    expect_release("workflow_dispatch", MAIN, "1.2.3", "false", "1.2.3")
    expect_release("workflow_dispatch", MAIN, "1.2.3", "true", "1.2.3")
    for event, ref, version, retain in [
        ("push", MAIN, "1.2.3", "false"),
        ("pull_request", "refs/pull/42/merge", "1.2.3", "true"),
        ("workflow_dispatch", "refs/heads/feature", "1.2.3", "false"),
        ("workflow_dispatch", "refs/tags/v1.2.3", "1.2.3", "true"),
        ("workflow_dispatch", MAIN, "", "true"),
        ("workflow_dispatch", MAIN, "v1.2.3", "true"),
        ("workflow_dispatch", MAIN, "1.02.3", "false"),
        ("workflow_dispatch", MAIN, "1.2.3-SNAPSHOT", "true"),
        ("workflow_dispatch", MAIN, "1.2.3\n-spoofed", "false"),
    ]:
        expect_rejected(event, ref, version, retain)


def default_revision():
    source_pom = ElementTree.parse("pom.xml").getroot()
    revision = source_pom.findtext("m:properties/m:revision", namespaces=MAVEN_NS)
    if not revision or not revision.endswith("-SNAPSHOT"):
        raise RuntimeError("The default reactor revision must be a snapshot")
    return revision


if __name__ == "__main__":
    mode, release_version = sys.argv[1:]
    if mode == "probe":
        verify_guards()
        if not release_version:
            subprocess.run(
                ["./mvnw", "-B", "-ntp", "-DskipTests", "-Drevision=1.2.3", "package"], check=True,
            )
            verify_package("1.2.3")
    elif mode == "check":
        verify_package(release_version or default_revision())
    else:
        raise ValueError(f"Unknown verification mode: {mode}")
