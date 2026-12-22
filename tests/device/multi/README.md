# 双指、删除与跨输入框回放

只在专用 QingyanMitLab 模拟器上运行。使用 1080 × 2184、420 dpi、三键底部导航条的竖屏配置，选中轻言中文全拼。测试会向当前输入法注入触摸事件。在本目录构建后安装到测试模拟器。

```sh
bash build.sh
adb -s "$ANDROID_SERIAL" install multi.apk
adb -s "$ANDROID_SERIAL" shell am instrument -w -r lab.qymit.multi/.Replay
```

每次构建使用独立的临时签名。若更换测试包，请先在该模拟器上移除旧的 lab.qymit.multi 测试应用。

每条 `row` 都给出 PASS 或 FAIL。完整回放应同时出现 `run=PASS passed=48 failed=0` 和 `INSTRUMENTATION_CODE: -1`。启动失败或注入异常会给出 error。只依据命令退出状态无法判断测试成败。

- 英文部分检查双指的抬起顺序、一次大写、同键双指、第二指延迟松手、取消双指和手指漂移。删除测试分别在 85 毫秒取消、480 毫秒取消、900 毫秒松手。结束时立即读取正文，随后继续监听 850 毫秒，检查是否还在误删。日志中的时间从按下开始计。
- 九键部分检查首键按到一半时重连、反向抬指、同键双指、第二指延迟松手、删空拼音即停、单码修改、重输后提交原始数字和双指取消。
- 中文部分检查长按只清除待选拼音、再次退格删除正文，以及输入连接重建、切换普通输入框和密码框。密码框逐键核对测试字符串与组合状态，日志仅显示密码长度。

## 参数

将 `-e 名称 值` 放在组件名 `lab.qymit.multi/.Replay` 前。坐标以屏幕左上角为原点，单位为像素。

| 名称 | 用途 |
| --- | --- |
| suite | 默认 all。en 仅测英文操作，zh 仅测中文和编辑器切换，actions 单测回车键切换，context 单测上下文和相邻错序 |
| gestures | 传 1 时在专用模拟器中临时将合成文本框切到普通模式，追加 6 项滑删、撤销、取消及组合输入边界测试。完整回放共 54 项。 |
| nine、english | 初始为九键或英文时相应传 1。九键起始会先切回全拼，测试结束再切回九键 |
| rows | 三行字母中心纵坐标，例如 1562,1698,1834 |
| r1、r2、r3 | 分别覆盖一行，传入首键中心横坐标、纵坐标、相邻键间距，例如 66,1562,105.4 |
| space、lang、layout | 空格、中英、顶栏工具菜单的位置，分别传 x,y |
| del、shift | 删除和大写的位置，分别传 x,y |

九键候选、重输和中英切换由项目根目录的 `python3 tests/emulator.py` 检查。执行 `python3 tests/emulator.py --help` 查看单独覆盖九键行列、候选与选音位置的选项。

单独检查回车键缓存时，保持中文全拼并执行以下命令。测试依次切换“发送”“搜索”“换行”，核对显示给无障碍服务的按键名称和节点身份，预期 3 项通过。

```sh
adb -s "$ANDROID_SERIAL" shell am instrument -w -r -e suite actions lab.qymit.multi/.Replay
```

### 上下文专项

只在离线临时模拟器中使用内置词典，启用万象完整简体 LTS，关闭 4M，使用默认的光标前文开关，清洁学习记录，中文全拼起步。运行 `adb -s "$ANDROID_SERIAL" shell am instrument -w -r -e suite context lab.qymit.multi/.Replay`。两种布局各测无痕框、普通框、同长度改写为句号、移动光标后插入和相邻两键错序，共 10 项。测试只使用编造文字，不要求将模型放入仓库。
