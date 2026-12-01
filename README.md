# lofla库存本

Lofla 自用的进货 / 出货库存记录 App（安卓），同一份代码也提供电脑网页版，两边通过邮箱登录同步。

## 功能

- 首页是顾客列表：点「新增顾客」添加，长按顾客修改信息（名字、电话、地址、备注），信息页底部有「删除顾客」
- 供应商：首页的「供应商」页可新增供应商（名字、电话、地址、备注），长按修改，点进去看他的进货记录并记一笔进货；在「进货入库」里记进货时也可以选供应商
- 点顾客或供应商的地址（列表上的地址、详情页顶部的地址行）可打开手机上的地图软件导航，也可复制地址
- 点顾客进入该顾客的页面，按月查看他的送货记录，点「记一笔」出货；只有进入顾客页面才能看到他的专属记录
- 记一笔可以多选商品，每个商品单独填数量和单位；长按一条记录可以修改或删除
- 每个商品各有送达状态，支持部分送达：订了 16 桶这次只送 6 桶，点商品右边的状态按钮，填「本次送达数量」6，之后再送时默认填还差的数量，状态显示「已送 6/16」。每笔记录顶部的总按钮可一键全部送达；首页顾客旁显示还有几项没送完
- 界面支持中文和德语（菜单里「语言 / Sprache」切换，第一次打开跟随手机系统语言）
- 「进货入库」在首页最上面，记录进货、补充库存
- 库存页：按商品和单位自动计算当前库存（进货 − 出货），库存为负时标红
- 导出送货明细：可选月份、顾客（或全部顾客）、格式（PDF 或 CSV）和文件语言，文件内容默认德语（德语 CSV 用分号分隔、小数逗号，德语版 Excel 直接打开），带送达状态，末尾有当月各商品合计
- 单位自己添加和删除；月度汇总；全部记录 CSV 备份和导入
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
