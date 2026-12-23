# CI 配置（需手动启用）

`build-apk.yml` 是 GitHub Actions 工作流：拉取上游源码 → 三 ABI 交叉编译 → 编译 APK → 上传产物。

它放在这里而不是 `.github/workflows/` 的原因：本仓库首次推送所用的 GitHub Token 只有
`repo` / `gist` / `read:org` 权限，缺少 `workflow` scope，GitHub 会拒绝包含工作流文件的推送。

启用方式（任选其一）：

1. 网页端：在仓库里新建 `.github/workflows/build-apk.yml`，把本目录同名文件内容粘贴进去并提交；
2. 本地用带 `workflow` scope 的 token 重新登录后执行：
   ```bash
   gh auth refresh -s workflow
   git mv docs/ci/build-apk.yml .github/workflows/build-apk.yml
   git commit -m "ci: enable build-apk workflow" && git push
   ```
