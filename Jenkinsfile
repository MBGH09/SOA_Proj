// BloodNet declarative pipeline.
// Agent: Linux, or any agent with bash on PATH, plus JDK 21, Maven 3.9,
// Git, Docker Engine, and Docker Compose v2.
// The Jenkins OS user must be allowed to use the Docker daemon.
// Shell steps call ci/jenkins/*.sh. This file stores no database password,
// JWT secret, Neon URL, or API token.

pipeline {
    agent any

    options {
        skipDefaultCheckout(true)
        disableConcurrentBuilds()
        timeout(time: 120, unit: 'MINUTES')
        buildDiscarder(logRotator(numToKeepStr: '15'))
    }

    environment {
        IMAGE_PREFIX = 'bloodnet'
        MAVEN_ARGS = '-B -ntp'
    }

    stages {
        stage('Checkout') {
            steps {
                checkout scm
                script {
                    env.GIT_COMMIT = sh(script: 'git rev-parse HEAD', returnStdout: true).trim()
                    env.GIT_BRANCH_NAME = sh(script: 'git rev-parse --abbrev-ref HEAD', returnStdout: true).trim()
                }
                sh 'bash ci/jenkins/show-revision.sh'
            }
        }

        stage('Validate Docker Configuration') {
            steps {
                sh 'bash ci/jenkins/validate-docker.sh'
            }
        }

        stage('Build and Test Backend') {
            steps {
                sh 'bash ci/jenkins/test-backend.sh'
            }
            post {
                always {
                    junit allowEmptyResults: true, testResults: 'gateway/target/surefire-reports/*.xml,service-donneurs/target/surefire-reports/*.xml,service-demandes/target/surefire-reports/*.xml,service-don-stock/target/surefire-reports/*.xml,service-cnts/target/surefire-reports/*.xml'
                }
            }
        }

        stage('Build Frontend') {
            steps {
                sh 'bash ci/jenkins/build-frontend.sh'
            }
        }

        stage('Build Backend Docker Images') {
            steps {
                sh 'bash ci/jenkins/build-backend-images.sh'
            }
        }

        stage('Docker Image Validation') {
            steps {
                sh 'bash ci/jenkins/validate-images.sh'
            }
            post {
                always {
                    archiveArtifacts artifacts: 'image-validation.txt', allowEmptyArchive: true
                }
            }
        }

        stage('Pipeline Summary') {
            steps {
                sh 'bash ci/jenkins/summary.sh'
            }
        }
    }

    post {
        always {
            script {
                echo "Commit: ${env.GIT_COMMIT ?: 'unknown'}"
                echo "Branch: ${env.GIT_BRANCH_NAME ?: 'unknown'}"
                echo "Pipeline result: ${currentBuild.currentResult}"
            }
            sh 'bash ci/jenkins/cleanup-images.sh'
        }
        success {
            echo 'BloodNet pipeline succeeded. Render and Neon were not deployed.'
        }
        failure {
            echo 'BloodNet pipeline failed. See the failed stage and the JUnit report. Render and Neon were not deployed.'
        }
    }
}
