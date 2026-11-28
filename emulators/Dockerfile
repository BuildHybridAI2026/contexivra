# Firebase Emulator Suite (Auth + Firestore) for local development.
# The emulators need Node.js and a Java runtime (21 or higher).
FROM node:24-bookworm-slim

COPY --from=eclipse-temurin:21-jre /opt/java/openjdk /opt/java/openjdk
ENV JAVA_HOME=/opt/java/openjdk
ENV PATH="${JAVA_HOME}/bin:${PATH}"

RUN npm install -g firebase-tools@15.37.0 \
  && firebase setup:emulators:firestore \
  && firebase setup:emulators:ui

WORKDIR /workspace
EXPOSE 4000 4400 4500 8080 9099 9150

# A "demo-" project never reaches real Firebase resources.
CMD ["firebase", "emulators:start", "--project", "demo-contexivra", "--only", "auth,firestore", "--import", "/data", "--export-on-exit", "/data"]
