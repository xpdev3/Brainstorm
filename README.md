# Brainstorm

Source code only. Documentation, deep dives, previews and release artifacts live in the
Google Drive vault (`Brainstorm — Project Vault`).

```
projects/tiltsecret/src/brainstorm/tilt/   7 Java sources  — anamorphic lockscreen engine
projects/tiltsecret/sql/                   device_profiles + tilt_vault schema
projects/chirpdrop/src/ChirpDrop.java      acoustic modem: modulator + receiver
```

Build (no dependencies, JDK 8+):

```bash
javac -d out projects/tiltsecret/src/brainstorm/tilt/*.java
java  -cp out brainstorm.tilt.TiltSecret "STAY CURIOUS" --out secret.bmp

javac -d out projects/chirpdrop/src/ChirpDrop.java
java  -cp out ChirpDrop encode "SEC-KEY:77A9-F012" out.wav
java  -cp out ChirpDrop decode recording.wav
```
