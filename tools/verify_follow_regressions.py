"""Run the v174 follow regression cases against compiled app code and temporary SQLite.

First build :app:bundleAppReleaseDebugClassesToRuntimeJar. Set JAVA_HOME and ANDROID_HOME
to the build JDK/SDK. The bridge only substitutes the application database connection.
"""
import json
import os
from pathlib import Path
import sqlite3
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1]


def sqlite_worker():
    with sqlite3.connect(":memory:", isolation_level=None) as connection:
        for line in sys.stdin:
            sql, bindings = json.loads(line)
            try:
                reply = {"rows": connection.execute(sql, bindings).fetchall()}
            except sqlite3.DatabaseError as error:
                reply = {"error": str(error)}
            print(json.dumps(reply), flush=True)


def run():
    jdk = Path(os.environ["JAVA_HOME"]) / "bin"
    sdk = Path(os.environ["ANDROID_HOME"])
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home() / ".gradle")) / "caches/modules-2/files-2.1"
    compiled = ROOT / "app/build/intermediates/runtime_app_classes_jar/appReleaseDebug/bundleAppReleaseDebugClassesToRuntimeJar/classes.jar"
    jars = [compiled, sdk / "platforms/android-35/android.jar"]
    for group, name, version in [("org.greenrobot", "greendao", "3.0.0"), ("com.alibaba", "fastjson", "1.2.83"),
                                 ("org.jetbrains.kotlin", "kotlin-stdlib", "2.2.10")]:
        jars.append(next((cache / group / name / version).glob(f"*/{name}-{version}.jar")))
    for jar in jars:
        if not jar.is_file():
            raise FileNotFoundError(jar)
    with tempfile.TemporaryDirectory(prefix="follow-regression-") as temp:
        scratch = Path(temp)
        shim = scratch / "EhDB.java"
        shim.write_text(
            "package com.hippo.ehviewer; import org.greenrobot.greendao.database.Database;"
            "public final class EhDB { public static Database database;"
            "public static Database getDatabase() { return database; } }", encoding="utf-8")
        cp = os.pathsep.join(map(str, jars))
        sources = sorted((ROOT / "tools/follow_regression").glob("*.java"))
        subprocess.run([str(jdk / "javac"), "-encoding", "UTF-8", "-proc:none", "-cp", cp,
                        "-d", temp, str(shim), *map(str, sources)], check=True)
        subprocess.run([str(jdk / "java"), "-cp", temp + os.pathsep + cp,
                        "com.hippo.ehviewer.subscription.FollowRegression",
                        sys.executable, str(Path(__file__).resolve())], check=True)


if __name__ == "__main__":
    if sys.argv[1:] == ["--sqlite-worker"]:
        sqlite_worker()
    else:
        run()
