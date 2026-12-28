# How To initiate this Project as a Github Repo

MidnightLandNav is ready for its first Git commit. I added build and setup instructions to the [README](/mnt/Storage02/SoftwareDev/MidnightLandNav/README.md), updated Git’s ignore rules to keep local Android Studio settings, SDK paths, build output, and signing files out of the commit, and fixed the installer to use this project’s directory.

The debug APK built successfully and the unit test passed. I verified the first-commit file list, including the Gradle wrapper and both executable scripts. I left the folder uninitialized so you can choose the GitHub owner and visibility.

Create an [empty GitHub repository](https://github.com/new) named `MidnightLandNav` and leave GitHub’s README, `.gitignore`, and license options unchecked. Then run these commands from the project folder, replacing `OWNER` with your GitHub username or organization.

```bash
git init -b main
git config core.fileMode false
git add .
git update-index --chmod=+x gradlew Scripts/install_android_app.sh
git diff --cached --stat
git commit -m "Initial commit"
git remote add origin https://github.com/OWNER/MidnightLandNav.git
git push -u origin main
```

The file-mode setting prevents this drive from marking every file executable in Git. The following command sets the executable bit for the two scripts that need it.