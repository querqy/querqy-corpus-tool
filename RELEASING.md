# Releasing

Releases are cut by the **Release** workflow (`.github/workflows/release.yml`). The only artifact
published is the fat jar `querqy-corpus-tool-<version>.jar`.

## Cut a release

1. Make sure `main` is green and the pom version is `<version>-SNAPSHOT`.
2. GitHub: **Actions → Release → Run workflow**, or

   ```
   gh workflow run release.yml -f release_version=1.1
   ```

   Optional inputs: `next_version` (default: minor + 1, e.g. `1.2-SNAPSHOT`) and `draft`
   (default `true`).
3. The workflow checks the versions, sets the release version, runs `mvn verify`, commits
   `Release <version>`, tags `v<version>`, bumps the pom to the next `-SNAPSHOT`, pushes the branch
   and tag, and creates the GitHub release with the fat jar and auto-generated notes
   (categorised via `.github/release.yml`, driven by PR labels).
4. Review the draft under **Releases**, edit the notes if needed (e.g. a short summary on top), and
   publish it.

Nothing is pushed if the version checks, the tests or the license header check fail.

## If the release step fails after the push

The tag and commits are already on `main`. Create the release by hand from the tag, using the jar
from the failed run's log or a local build of the tag:

```
git checkout v<version> && mvn verify
gh release create v<version> target/querqy-corpus-tool-<version>.jar --verify-tag --title <version> --generate-notes
```
