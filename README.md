# lofla库存本

Lofla 自用的进货 / 出货库存记录 App（安卓），同一份代码也提供电脑网页版，两边通过邮箱登录同步。

## 功能

- 记一笔：进货 / 出货，数量、单位、商品名称、顾客名字（选填）、日期、备注
- 单位、商品名称、顾客名字都由自己添加，长按可删除
- 选好单位后记账，选中商品时自动带出上次用的单位，并显示该商品当前库存
- 库存页：按商品显示当前库存（进货合计 − 出货合计），同一商品用了不同单位时分开计算，库存为负时标红；点商品可查看它的全部记录
- 明细页：按月查看，按日期分组，可编辑、删除，可搜索商品、顾客、备注、数量
- 月度汇总：按月或按年，各商品的进货、出货、净增减，以及出货给了谁
- CSV 导出和导入，用于备份和换手机
- 邮箱验证码登录和云端同步（手机和网页共用）、App 内更新

## 目录

- `www/index.html`：整个界面和逻辑（手机和网页共用）
- `backend/`：Cloudflare Workers + D1，邮件验证码用 Resend，发件域名 `ledger.lofla.at`
- `android/`：Capacitor 安卓工程，包名 `com.lofla.inventory`
- `.github/workflows/`：`build.yml` 构建签名 APK 并发布到 Releases，`backend.yml` 部署后端和网页版

## 第一次部署（GitHub 仓库 `lotusVienna/lofla-inventory`）

在仓库 Settings → Secrets and variables → Actions 添加：

- 后端：`CLOUDFLARE_API_TOKEN`、`CLOUDFLARE_ACCOUNT_ID`、`RESEND_API_KEY`
- 签名：`KEYSTORE_BASE64`、`KEYSTORE_PASSWORD`、`KEY_ALIAS`、`KEY_PASSWORD`

推送到 `main` 后：

1. `Deploy backend` 自动创建 D1 数据库 `lofla-inventory`、部署 Worker `lofla-inventory-api`，并同时发布网页版。
2. `Build and Release APK` 自动构建，在 Releases 里生成 `lofla-inventory.apk`。
3. 手机下载安装；以后 App 打开时会检查新版本，也可以在菜单里点「检查更新」。

网页版地址：`https://lofla-inventory-api.<你的 workers.dev 子域>.workers.dev`。
如果这个地址和 `www/index.html` 里的 `API` 常量不一致，改常量后再推送一次。

## 注意

- 签名密钥文件（`.jks`）和密码不要上传到仓库，请单独备份，丢失后只能卸载重装。
- Cloudflare API 令牌有有效期，到期前需要重新创建并更新 GitHub Secret。
- 数据先存在本机，离线也能记账；登录后自动同步。没登录时卸载 App 会丢数据，请登录或定期导出 CSV。
