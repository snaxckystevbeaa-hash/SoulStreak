SOULSTREAK - BUILD THE PLUGIN JAR WITH GITHUB ACTIONS

This project is configured for Paper 1.21.11 and Java 21.
GitHub Actions will compile it and publish the JAR as a downloadable artifact.

STEPS
1. Sign in to https://github.com/ and open https://github.com/new
2. Create a repository named SoulStreak. Public or Private is fine.
3. Extract this ZIP on your computer.
4. In the new GitHub repository, choose Add file > Upload files.
5. Upload the CONTENTS of the extracted folder (pom.xml, src folder,
   .github folder and this README). Make sure pom.xml is at the repository root.
6. Commit the uploaded files.
7. Open the repository's Actions tab and select "Build SoulStreak plugin".
   The build starts automatically after the commit. If needed, click
   "Run workflow".
8. Open the completed green workflow run. Under Artifacts, download
   "SoulStreak". Extract that download to get SoulStreak-1.0.jar.
9. Put SoulStreak-1.0.jar in the server's plugins folder and restart the server.

If the build fails, open the workflow run and inspect the "Build plugin" step.
The error shown there will identify whether the Paper API version or source
code needs changing. This environment could not run the dependency download
because outbound network access is unavailable, so the cloud workflow performs
that dependency resolution and compilation.
