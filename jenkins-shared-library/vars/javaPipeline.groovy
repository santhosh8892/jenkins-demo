def call(Map config) {

    pipeline {

        agent none

        environment {

            APP_NAME = "${config.appName}"

            AWS_REGION = "${config.awsRegion}"

            ECR_REGISTRY = "${config.ecrRegistry}"

            ECR = "${config.ecrRegistry}/${config.appName}"

            TRIVY = 'C:\\Users\\santh\\AppData\\Local\\Microsoft\\WinGet\\Packages\\AquaSecurity.Trivy_Microsoft.Winget.Source_8wekyb3d8bbwe\\trivy.exe'

            AWS_CLI = 'C:\\Users\\santh\\AppData\\Local\\Programs\\Amazon\\AWSCLIV2\\aws.exe'
        }

        options {
            skipDefaultCheckout(true)
        }

        stages {

            // EC2 Linux Agent

            stage('Build and SonarQube') {

                agent {
                    label 'ec2'
                }

                stages {

                    stage('Checkout') {

                        steps {

                            echo "Checking out ${env.APP_NAME}"

                            checkout scm
                        }
                    }

                    stage('Maven Build') {

                        steps {

                            echo 'Building Java application'

                            sh 'mvn clean verify'
                        }
                    }

                    stage('SonarQube Scan') {

                        steps {

                            withSonarQubeEnv('sonar-server') {

                                sh '''
                                    mvn org.sonarsource.scanner.maven:sonar-maven-plugin:5.5.0.6356:sonar \
                                    -Dsonar.projectKey=$APP_NAME \
                                    -Dsonar.qualitygate.wait=true
                                '''
                            }
                        }
                    }

                    stage('Stash Files') {

                        steps {

                            stash name: 'build',
                                  includes: 'target/*.jar,Dockerfile'
                        }
                    }
                }
            }

            // Windows Built-In Node

            stage('Docker and ECR') {

                agent {
                    label 'built-in'
                }

                stages {

                    stage('Unstash Files') {

                        steps {

                            deleteDir()

                            unstash 'build'

                            bat 'dir'
                        }
                    }

                    stage('Docker Build') {

                        steps {

                            echo 'Building Docker image'

                            bat 'docker build -t %ECR%:%BUILD_NUMBER% .'
                        }
                    }

                    stage('Trivy Scan') {

                        steps {

                            bat '"%TRIVY%" --version'

                            bat '"%TRIVY%" image --image-src docker --severity HIGH,CRITICAL --exit-code 1 %ECR%:%BUILD_NUMBER%'
                        }
                    }

                    stage('ECR Login') {

                        steps {

                            withCredentials([

                                usernamePassword(
                                    credentialsId: 'aws-credentials',
                                    usernameVariable: 'AWS_ACCESS_KEY_ID',
                                    passwordVariable: 'AWS_SECRET_ACCESS_KEY'
                                )

                            ]) {

                                bat '"%AWS_CLI%" sts get-caller-identity'

                                bat '"%AWS_CLI%" ecr get-login-password --region %AWS_REGION% | docker login --username AWS --password-stdin %ECR_REGISTRY%'
                            }
                        }
                    }

                    stage('Docker Push') {

                        steps {

                            echo 'Pushing Docker image to ECR'

                            bat 'docker push %ECR%:%BUILD_NUMBER%'
                        }
                    }
                }

                post {

                    always {

                        bat(
                            script: 'docker logout %ECR_REGISTRY%',
                            returnStatus: true
                        )
                    }
                }
            }
        }

        post {

            success {

                echo 'CI Pipeline Successful'

                echo "Application: ${env.APP_NAME}"

                echo "Docker Image: ${env.ECR}:${env.BUILD_NUMBER}"
            }

            failure {

                echo 'CI Pipeline Failed'
            }

            always {

                echo "Build Number: ${env.BUILD_NUMBER}"

                echo "Build URL: ${env.BUILD_URL}"
            }
        }
    }
}
