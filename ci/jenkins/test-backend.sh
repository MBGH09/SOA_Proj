#!/usr/bin/env bash
set -euo pipefail

echo "java: $(java -version 2>&1 | head -n 1)"
mvn -version
if ! mvn -version | grep -q 'Java version: 21\.'; then
    echo "Maven must run on JDK 21. Set JAVA_HOME to a JDK 21 installation and put it first on PATH."
    exit 1
fi
if ! mvn -version | grep -q 'Apache Maven 3\.9\.'; then
    echo "Maven 3.9 is required."
    exit 1
fi

modules=(gateway service-donneurs service-demandes service-don-stock service-cnts)
for module in "${modules[@]}"; do
    echo "Testing ${module} from ${module}/pom.xml"
    mvn -f "${module}/pom.xml" ${MAVEN_ARGS:-"-B -ntp"} test
done

missing=0
for module in gateway service-donneurs service-demandes service-cnts; do
    if ! ls "${module}/target/surefire-reports/"*.xml >/dev/null 2>&1; then
        echo "No JUnit XML for ${module}"
        missing=1
    fi
done
if ! ls service-don-stock/target/surefire-reports/*.xml >/dev/null 2>&1; then
    echo "NOTE: the Compose module service-don-stock/pom.xml has no tests. The nested tree service-don-stock/service-don-stock is not built."
fi
exit "$missing"
