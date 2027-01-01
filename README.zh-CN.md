# AllMyBatteries 安卓助手

[English](README.md) · [下载 APK](https://allmybatteries.jylljy.com/zh-Hans/android-helper/) · [GitHub Releases](https://github.com/LAgagggggg/AllMyBatteriesAndroidHelper/releases/latest) · [通信协议](PROTOCOL.md)

在 Apple 设备的 [AllMyBatteries](https://allmybatteries.jylljy.com/zh-Hans/) 中查看安卓手机或平板的电量和充电状态。助手通过本地 Wi-Fi 共享数据，无需注册账号或经过云端中转。

<img src="docs/dashboard-zh.png" width="260" alt="安卓助手的电量、共享状态与上次读取时间">

## 添加设备

1. 将两台设备连接到同一个可信且支持 IPv4 的 Wi-Fi 网络。
2. 从[发布页](https://github.com/LAgagggggg/AllMyBatteriesAndroidHelper/releases)下载 APK，在 Android 7 或更高版本上安装并打开。首次打开后会自动开始共享。
3. 在 Apple 设备上打开 AllMyBatteries，进入「添加设备 → 实验性设备 → 安卓」，允许访问本地网络，然后选择安卓设备。
4. 助手首页的「上次读取」显示最近一次成功响应请求的时间，任何客户端的读取都会更新它。点按「设备名称」可以修改显示名称。

**从 1.0 升级时请注意**，1.1 更换了签名密钥，需要先卸载 1.0 再安装 1.2。卸载会清除本地设置，可能还需要在 Apple 设备上重新添加。已安装 1.1 的用户可以直接升级。

## 蓝牙 X Track（实验性功能）

如果安卓设备支持 BLE 广播，请开启「蓝牙 X Track」，并按提示允许访问附近的设备。AllMyBatteries 下次通过 Wi-Fi 读取电量时会自动关联设备。之后，电量百分比以蓝牙或 Wi-Fi 最近一次读取的结果为准。充电状态仍需通过 Wi-Fi 获取。

如果只想通过蓝牙查看电量，可在「添加设备 → 蓝牙」中查找安卓系统的蓝牙名称，无需连接 Wi-Fi。这样会单独添加一个设备。如果名称超过 29 个 UTF-8 字节，请在安卓系统设置中缩短蓝牙名称，再暂停并恢复共享。

蓝牙共享默认关闭。开启后，附近的设备无需配对即可看到系统蓝牙名称和随机标识并读取电量。关闭再开启「蓝牙 X Track」会更换标识，下次通过 Wi-Fi 读取电量时会自动更新关联。暂停共享会同时停止 Wi-Fi 和蓝牙共享。

## 隐私

**加入公共网络前，请暂停共享。** 任何能连接到助手服务的客户端都可以读取设备名称、型号、Android ID、电量和充电状态。通信采用未加密的 HTTP，没有配对或身份验证。暂停后会停止网络服务和 Bonjour 广播，重启后仍保持暂停。

## 常见问题

- **找不到设备** — 请检查 Apple 设备上的本地网络权限。访客网络、无线客户端隔离和部分 VPN 可能阻止设备发现或通信。
- **重启后没有恢复共享** — 点按「开机自启动」，查看系统是否提供自启动开关。重启后需要先解锁设备。如果曾强行停止助手，请手动打开一次。
- **锁屏后停止共享** — 查看「电池优化」和「连接帮助」。允许后台活动可能增加耗电量。通知权限可按需开启。

## 构建与贡献

[英文说明](README.md#build-and-test)提供了构建命令、测试步骤和官方签名证书指纹。提交问题时请附上系统版本、设备型号和复现步骤，并从截图或日志中移除设备标识、名称和网络地址。

助手源码采用 [MIT 许可证](LICENSE)。AllMyBatteries 名称和标志用于标识官方应用，许可证不授予商标权。第三方依赖遵循各自的许可证。
