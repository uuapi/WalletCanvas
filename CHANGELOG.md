# Changelog

## 0.1.32

- **场景规则可换任意设计、可调优先级**：深色、定时、周末定时、充电中与低电量规则可以在设置页「规则优先级与设计」里换成任意已保存或自定义设计；切换规则开关会保留已有选择，只有原设计已不存在时才回退默认内置设计。规则可用「上移 / 下移」调整顺序，多条规则同时满足时排在前面者生效；切换开关或更换设计不再移动规则原来的位置。每日轮换固定在内置设计之间轮换，不参与单个设计更换。更换设计与调整优先级后同样触发自动备份、停止 Wallet 并记录时间线。
- **App 内一键恢复自动备份**：设置页「数据 → 自动备份」列出下载目录 WalletCanvas/backups 中最近 10 份自动备份的时间与大小，点「恢复」并确认后整体替换当前配置（卡片、设计、规则与全部设置）、重新发布卡面并停止 Wallet，重新打开后生效；读取失败或内容无法识别时不改动任何数据，列表可随时刷新。
- 质量：新增 9 个单元测试（共 87 个）。

## 0.1.31

- **批量套用一次完成**：批量套用内置设计改为调用 `ArtworkCoordinator.applyBatch()`，多张卡片只发布一次卡面图片（相同输出摘要只写一次）、只写一次配置、只触发一次自动备份、只强制停止一次 Wallet，并在时间线记一条「已批量套用设计」汇总事件；此前逐张套用时 N 张卡会生成 N 份自动备份（把较早的备份挤出最近 10 份的保留窗口）、重启 Wallet N 次并写入 N 条事件。
- 批量套用的逐卡更新抽成纯函数 `mergeBatchCards()`：沿用单卡套用的语义（槽位、历史最多 5 条、保留标签 / 隐藏 / 轮换、版本号递增），空键与重复键会被忽略。
- 质量：新增 6 个单元测试（共 78 个）。

## 0.1.30

- **读取失败不再被当成空数据**：界面快照只有「后端可达且文件确实不存在」时才把空内容视为首次启动的健康状态，后端不可达一律按读取失败处理；已识别记录里只要有一行无法解析就标记为部分损坏，卡片页提示列表与计数可能不完整，不再把坏行悄悄丢掉。
- **卡片页守住旧映射**：旧版本按原始 URL 摘要保存的卡片映射，在卡片列表、回退 / 还原、标签、隐藏、轮换、编辑器和批量套用中统一按实际存储键查找与写入，映射正常显示且不会再生成第二条记录。
- **删除设计清理更彻底**：删除设计时同步清掉卡片槽位、轮换列表、历史记录与相关规则中的引用，只指向该设计的规则一并移除；删除新卡自动换肤的内置设计时同时关闭这个开关，并在结果里说明停用了几条规则、是否关闭自动换肤。
- **自动备份失败不再静默**：套用、回退、单卡还原、还原全部原图、删除设计、五个场景规则开关与导入备份成功后都会触发自动备份；写入失败时删除写了一半的备份条目、在时间线记录失败，并在操作提示末尾追加「但自动备份失败，请检查存储空间」。导出备份、设计包、配置快照与 OneShot 界面遇到读取失败都会提示并停止，不再写出空文件。
- **读取失败处处如实提示**：设置页在配置或模块状态读不到时显示提示条与「重新读取」，依赖配置的开关禁用，隐私素卡颜色与设计管理标题改为失败文案；状态页在模块状态或已识别记录读不到时给出警告卡，结论显示「读取模块状态失败」；设计管理、OneShot、桌面小组件与快捷设置磁贴同样区分读取失败，小组件与磁贴不会再把失败显示成「等待打开 Wallet」或「隐私素卡已关闭」。
- **检查 / 替换次数跨重启累计**：安装 Hook 时合并旧状态而不是清零，计数按增量累加写入，写入失败时下次刷新重试同一批增量。
- **电池目录读取更稳**：充电中与低电量规则先按 `type` 为 `Battery` 的目录识别电池，再回退到常见名称；读不到时按未充电 / 电量未知处理，并每 10 分钟记录一次日志。
- **内存细节**：编辑器提取主色在没有任何不透明像素时也会回收临时位图。
- 质量：新增 11 个单元测试（共 72 个），`lintDebug` 保持 0 问题；README 同步。

## 0.1.29

- **配置读取失败不再覆盖已有数据**：配置文件存在但读不到或解析失败时，保存设计、套用、回滚、改规则、导入设计包、恢复与还原等所有写操作直接拒绝并提示「读取配置失败，未做任何修改」；读取失败也不再被缓存成空配置；导出设计包、快捷设置磁贴与桌面小组件的隐私开关在同一情况下同样不执行。
- **自动位点不再改动图标与插画**：自动 / 观察上下文下，只有已在本机映射过的卡面地址，或来自存放卡面的 Google 图片 CDN 的地址才会被识别记录、被全局隐私模式与场景规则替换；其他主机上的图标与扩展名像图片的地址一律原样放行，手动位点行为不变。
- **读不到数据时如实提示**：卡片页在配置读取失败时保留上次的列表并显示「读取失败」与「重新读取」按钮；状态页在配置读取失败时显示提示条，说明下方数量可能不完整且已有配置未被改动；状态读取失败时不再写入替换趋势采样，避免虚假的断崖。
- **编辑器更省内存、更好撤销**：提取照片主色时按尺寸降采样解码，不再整张解码大图；「保留原卡徽标与圆角」改为经临时文件原子落盘，下载期间再次切换开关会丢弃过期的下载结果，本次会话已下载过的原卡面重新开启时直接复用，开启、复用与关闭都记一步撤销；卡名输入与渐变起止色盘整体各记一步撤销；拖动色盘或滑杆时短暂停顿后再重合成预览。
- **配方粘贴完整重置**：粘贴配方会整体替换编辑器状态，照片、原卡保留、主色叠加、颜色变换、旋转翻转与徽标区域等配方不含的项目全部复位，渐变色与描边宽度直接取配方值，不再沿用上一份设计的残留。
- 质量：新增 4 个单元测试（共 61 个），`lintDebug` 保持 0 问题。

## 0.1.28

- **编辑器 · 图层更好摆**：图层列表改为按叠放顺序显示（最上层在前）；选中图层后出现「上移 / 下移 / 复制」按钮，可调整先后或一键生成副本，操作均可撤销。
- **编辑器 · 图层任意配色**：图层颜色在 6 个预设色之外新增「自定义」色盘，可拖选任意颜色；收起色盘、切换图层或开始其他编辑时，本次调色整体记为一步撤销。
- **编辑器 · 预览图上直接拖图层**：选中图层后可在预览画面里拖动来移动它，偏移按卡面宽高换算，松手记一步撤销；查看原图对比时拖动不生效。
- **设计管理 · 搜索**：设计列表上方新增搜索框，可按设计名称、模板名或 id 过滤；没有匹配时显示提示与「清除搜索」。
- **卡片页 · 按卡类型筛选**：识别到多种卡类型时，卡片页新增「全部类型 / 支付卡 / 公交卡 / 票券 / 未知类型」筛选行，可与搜索、状态、标签筛选叠加；「清除筛选条件」会一并复位。
- 文档：README 同步编辑器、设计管理、卡片页说明与路线图 0.1.28。

## 0.1.27

- **编辑器退出确认**：在卡面编辑器里做过修改后，点「取消」、下滑或返回会先询问是否放弃修改，避免误触丢失尚未保存的调整；只切换图层 / 打码选中项或预览原图不算修改。
- **撤销更完整**：显示卡名、照片主色叠加、防混淆色标、卡面光泽、描边开关与颜色、导入照片、改回模板等操作现在也能撤销 / 重做，重复点当前选项不记多余步骤。
- **大图更省内存**：合成卡面前按目标尺寸对本地照片与图片贴纸降采样解码，绘制完成后立即释放临时位图，大尺寸照片在编辑器里拖动预览更省内存。
- **空筛选一键复位**：卡片页筛选无结果时新增「清除筛选条件」按钮，点一下恢复全部卡片。
- 文档：README 同步编辑器说明与路线图 0.1.27。

## 0.1.26

- **安装包体积减半**：Release APK 从约 5.38 MB 降到约 2.7 MB。语言资源只保留简体中文与英文，几十种其它语言的库翻译不再打包；dex 与原生库改为压缩存放，下载体积明显下降，代价是安装时由系统解压一次、安装后占用略增。
- **清理冗余内容**：移除未直接使用的 lifecycle 显式依赖（仍由 activity-compose 间接引入，不影响功能）；打包时跳过第三方库的许可证文本；R8 将重命名的类归入同一包、模块入口与 Hook 类保持原名。
- 文档：README 同步体积说明与路线图 0.1.26。

## 0.1.25

- **设计管理即时刷新**：修复设计管理弹窗里重命名、删除、导入设计后列表不更新的问题；同时删除按钮补上统一的删除图标。
- **不可撤销操作统一确认**：删除设计、清空本地时间线、清空已识别记录现在都会先弹确认框，并写明影响范围——删除设计会提示正被多少张卡套用及「恢复原卡面」，清空时间线显示将删除的记录条数，清空已识别记录显示将清除的卡面数与记录条数。
- **刷新不再闪占位**：`rememberLoaded` 在重新加载时保留上一次的数据，状态页刷新时不再短暂闪出「正在读取状态…」占位，设置页刷新同样保留旧数据、不会闪空。
- 文档：README 同步设计管理、确认弹窗说明与路线图 0.1.25。

## 0.1.24

- **撤销栈补齐**：删除图层、删除 / 添加打码区域现在都会先记入撤销栈；图层的颜色、粗体、阴影、对齐、字体切换同样可撤销，重复点当前选项不产生多余记录。
- **滑杆一次拖动一步撤销**：图层的位置 / 缩放 / 不透明度 / 旋转 / 字号滑杆，以及打码区域的位置 / 大小滑杆，统一改用带起止回调的滑块，松手时只入栈一步，和编辑器里其它滑杆的样式与手感保持一致。
- 文档：README 同步撤销范围说明与路线图 0.1.24。

## 0.1.23

- **内置贴纸就地换款**：选中内置贴纸图层后，面板下方新增「更换贴纸」横向小行，当前贴纸以主题色高亮；点另一款即可在原有位置上直接替换，位置、缩放、旋转与不透明度全部保留，每次换款记一步撤销，重复点当前款不产生多余记录。
- **选中高亮细节**：贴纸瓦片新增选中态（主色容器 + 描边 + 名称变色），按下回弹与选中过渡均走减弱动效时长，关闭动效时直接切换。
- 文档：README 同步内置贴纸换款说明与路线图 0.1.23。

## 0.1.22

- **贴纸内置素材库**（路线图 M1 收尾）：图层区新增「内置贴纸（12 款）」面板，包含星星、闪光、爱心、皇冠、闪电、小花、钻石、月亮、叶子、太阳、盾牌、对勾；点选即加为贴纸图层，按压缩放回弹，动效关闭时直接切换。
- **矢量绘制**：新增 `StickerCatalog`，全部贴纸由路径与渐变程序化绘制，不依赖图片文件或素材包；`sticker` 图层只在 `text` 中保存贴纸 id，放大不糊，可随设计包与设计配方迁移到其他设备。
- **编辑器**：贴纸图层沿用位置 / 缩放 / 旋转 / 不透明度滑杆，图层列表显示中文贴纸名；内置贴纸自带配色，因此隐藏不适用的图层颜色选择；添加贴纸前自动记入撤销栈。
- **合成器**：`ArtworkComposer` 支持 `kind = "sticker"`，按卡宽 30% × 缩放绘制并以图层不透明度合成。
- **测试**：新增 `StickerCatalogTest`（2 个：id 与名称唯一、未知 id 回显），共 57 个单测。
- 文档：README 同步内置贴纸说明、图层类型、已知边界与路线图（M1 全部完成，下一步 M2 中英双语界面）。

## 0.1.21

- **原卡徽标区域手动框选**（路线图 M1 第一项）：设计编辑器「原卡徽标与圆角」新增手动框选。点击「手动框选徽标区域」后直接在下载的原卡面上拖拽：框内拖动移动整块、拖动四角手柄缩放、框外拖动重新画框；每次拖动记为一步撤销，支持「调整框选区域」与「恢复顶部通栏」。
- **合成**：`DesignSpec` 新增 `badgeRegion`（归一化矩形），合成器按该矩形从原图裁出徽标并叠回卡面同一位置；未设置时仍沿用「徽标保留比例」的顶部通栏方式，旧设计不受影响。
- **存储**：`badgeRegion` 随设计定义一起写入与读取，读取时自动夹紧到卡面内并保证最小边 6%，缺失字段为 `null`。
- **几何工具**：新增纯 Kotlin 的 `BadgeRegionMath`（夹紧、最小边、角点 / 整体拖拽、命中测试、像素裁剪），供编辑器与合成器共用。
- **测试**：新增 `BadgeRegionMathTest`（8 个）与 2 个桥接存储测试（缺失字段、越界夹紧），共 55 个单测。
- 文档：README 同步编辑器说明、原卡保留换肤与路线图（M1 仅剩「贴纸内置素材库」）。

## 0.1.20

- **趋势图细节**：替换趋势折线图的线宽、圆点半径、网格线与内边距全部按 dp 换算并随屏幕密度缩放（此前用固定像素，高密度屏上线条和圆点偏细）；绘图区左右各留 12dp 边距并给顶部留出余量，首个 / 末个采样点、最新点的脉冲光环与圆头线帽不再被画布裁切。
- **减弱动效补全**：底栏随滚动显隐的进出场动画、加载指示器 `WcSpinner` 的旋转改为读取 `motionDuration()` / `motionEnabled()`，系统关闭动效时直接切换、停止旋转。
- **隐私素卡色块**：设置页的 5 个颜色改由 `PrivacyColorSwatch` 绘制，按下回弹、选中色块放大并平滑过渡高亮描边、对勾与文字主色，动效关闭时直接切换。
- **卡片属性胶囊**：卡片行的类型、标签、已隐藏、轮换标记改用 `FlowRow`，一张卡同时带多个标记时在窄屏自动换行，不再溢出卡片。
- **模板缩略图淡入**：`WcTemplateSwatch` 在后台渲染完成后由品牌渐变占位淡入真实缩略图，避免瓦片突然跳图。
- **编辑器实时预览**：预览帧改为按 720px 目标宽度合成（`composeCard(…, targetWidth = 720)`），拖动亮度、阴影、渐变角度等滑块时更新更快；保存与导出 PNG 仍使用全尺寸。
- **指标瓦片**：`WcMetricTile` 没有说明文案时与状态标签之间同样保留一致的间距。
- 文档：README 同步预览合成宽度、趋势图与色块 / 胶囊细节；修正上一版 CHANGELOG 标题为实际发布的 0.1.19。

## 0.1.19

- **切页过渡与滚动位置保留**：四个页签改由 `AnimatedContent` 承载，新页自下而上轻移并淡入（260ms）、旧页更快淡出（150ms）；每个页签各自持有 `PageColumn` 与 `SaveableStateProvider`，切换页签后回到原来的滚动位置。动效关闭时直接切换。
- **列表动效**：卡片列表与时间线事件行接入 `animateItem`，搜索、筛选、标签切换导致条目增删或移动时平滑过渡，动效关闭时瞬时完成。
- **卡片缩略图**：`WcCardArt` 换图时旧图 → 新图交叉淡入（280ms），重新换肤或还原不再闪回占位；加载中显示流光骨架与卡面图标；图面叠加斜向高光与底部渐隐。缩略图合成改为按 420px 目标宽度直接合成（`composeCard(targetWidth = …)`），带原卡遮罩的卡面不再先按全尺寸合成再缩小。
- **Hero 与标签微动效**：`WcHero` 同心圆缓慢漂移、左上柔光、底部暗角，并有一道斜向高光定时扫过；`WcHeroTag` 状态圆点带呼吸光环；`WcMetricTile` 与 `HeroStat` 的数值改用 `MorphDigits`，数字变化时逐位滑动。以上全部遵循减弱动效，关闭时静止、不显示扫光。
- **模板瓦片与编辑器预览**：`WcTemplateTile` 按压缩放回弹，选中态底色、描边宽度、文字色与缩略图放大平滑过渡；设计编辑器预览帧之间交叉淡入，预览角标合并为单个 `WcPreviewTag` 并在「原图对比 / 照片底图 / 模板」间淡入淡出。
- **替换趋势图**：`HitSparkline` 改为平滑曲线 + 渐变填充，入场时曲线从基线生长、圆点弹入，最新采样点带脉冲光环，并补了一条中线网格。
- **内置模板细节**：10 套模板统一加左上柔光、斜向光泽与边缘暗角收尾（自定义双色渐变同样适用）；`stripe` 明暗相间条纹与斜向光带、`dots` 错位半调点阵向右下渐隐、`grid` 双向渐隐线与交点节点、`wave` 多层平滑波浪与半透明涌浪、`diagonal` 切割暗带 / 高光刃线 / 回声线、`mesh` 六处渐隐光斑、`carbon` 双色交替细编织与缎带高光、`noise` 粗细双层颗粒、`prism` 渐变折光带与亮边；卡名下方增加底部渐隐保证白字可读，`drawAccentMark` 色标改为渐变并带高光点。全部渲染保持确定性（固定随机种子），Wallet 侧输出与 App 内预览一致。
- 文档同步：README 补充界面动效说明、模板细节、缩略图合成与替换趋势图描述，修订「保存并套用」等措辞。

## 0.1.17

- **界面文案统一**：状态统一叫「换肤」（已换肤 / 原卡面），动作统一叫「套用」（卡片页、编辑器、时间线、提示语与事件标题不再混用「应用」）；卡面处理统计改为「检查 / 替换」（状态页指标「次检查 / 次替换」、「替换统计」、「替换趋势」与「累计检查 X 次 · 替换 Y 次 · 替换率 Z%」）；「清空已识别 URL」改名「清空已识别记录」，「单次写入缓存（OneShot）」改名「单次写入（OneShot）」，「新卡自动套肤」改名「新卡自动换肤」。
- **去掉界面里的技术黑话**：状态页副标题改为「为 Google Wallet 卡面换上新外观」，指标、检查项与提示不再出现共享桥、FLAG_SECURE、libxposed API、R8、Lanczos3、Glide、inode / SELinux、`seen.json` / `config.json`、JSON 等实现细节；编辑器、OneShot、设计管理、设置页与桌面小组件文案同步调整，全局模式切换的提示与时间线事件改为中文名（隐私素卡模式 / 演示模式 / 普通模式），导入配方后的提示改为「可在『卡片』页套用」。
- **不再向用户暴露位点计数**：导入配置备份的时间线详情与结果提示去掉「位点 N」；OneShot 列表的卡片缩略图在无可用设计时同样显示原卡面。README 中的界面说明与功能名称同步更新。

## 0.1.16

- **未套用卡面时预览原卡面**：以前未套用设计的卡片（含已还原 / 已禁用 / 仅隐藏）在「卡片」列表与「选择卡面」面板里只显示灰色占位图标，看不到卡片原本的样子。现在 `WcCardArt` 在 `spec == null` 且拿到 `originalUrl` 时，通过新增的 `OriginalArt` 加载器下载该卡的原卡面（即 `seen.json` 里记录、Wallet 实际加载的卡面 URL），解码为 420px 宽的缩略图：文件缓存在 App 私有 `cacheDir/originals/<sha256(canonicalUrl)>.img`，进程内另有 24 条 LRU；下载失败时先回退原始 URL → 规范化 URL（去掉 `=w480` 等尺寸后缀与易变 query），仍失败则保留占位图并记住失败状态，列表滚动不会反复重试；缓存目录超过 300 个文件时按最后修改时间清理最旧的。列表缩略图与选择面板里的「当前卡面预览」都生效，「未套用时显示 Wallet 原图」的说明与显示一致。
- 原卡面来自网络下载，因此首次显示需要联网；未联网、URL 已过期或请求失败时继续显示原来的占位图，不影响换肤与还原流程。

## 0.1.15

- **Hook 热路径减负**：`ArtworkResponder` 新增 URL → 卡身份摘要（规范化 / 原始两种键）的 256 条 LRU 缓存，一次卡面加载经过多个 setter 时不再重复做 `canonicalize` 与 SHA-256；`artworks/*.png` 的 PNG 校验结果按文件 stamp（修改时间 + 大小）缓存在 `BridgeStore`，命中时不再重复读文件头；命中计数 `flushCounters()` 改为投递到 `seen.json` 的单线程写入队列执行，不再在决策线程上写 `status.json`；隐私 / 演示 / 单卡隐藏的特殊图统一经 `BridgeStore.artworkUri()` 解析，Hook 侧不再自行拼接绝对路径。
- **修复 `observe` 位点触发自动套肤**：`autoSkinNewCards` 现在只对用户配置的位点（非 `auto` 且非 `observe` 上下文）生效，`Uri.parse` 观察位点不再给未映射图片套用内置设计；`observe()` 先做卡面 URL 形态预筛，非卡面 URL 不读配置直接返回。
- **自动探测负缓存**：`auto-hooks.json` 升级为 `{"version":3,"walletStamp":"…","sites":[...]}`。`walletStamp` 由 Wallet APK 的「路径 : 修改时间 : 长度」组成；启动时 stamp 相同则直接复用缓存（**包括空列表**——当前版本探测不到位点时不再每次冷启动都重扫 dex），stamp 变化或版本号不匹配才重扫并写回；APK 路径不可读时回退为逐条反射校验；探测抛异常时不写缓存。日志：`auto probe: reusing N cached site(s)` / `auto probe: Wallet build changed, rescanning (cached N site(s))` / `auto probe: scanning Wallet build`。
- **「已识别卡面」口径**：状态页指标「已识别 URL」改名「已识别卡面」，按 `sha256` 去重后计数（副标题「来自 Wallet 卡面加载（去重后）」），诊断报告新增 `seenRecords` 记录原始条数。
- **界面快照单次 `su` 批读**：新增 `RootShell.readTexts()`（一次 `su` 分段读取并用随机 nonce 标记切分）与 `BridgeStore.readUiSnapshot()`（批读失败自动回退逐文件读）；状态页、卡片页、设置页、设计管理、OneShot 与桌面小组件全部改走这一入口，打开页面时的 `su` 调用从 3 次降为 1 次。
- **单元测试**：新增 `ArtworkResponderTest`（14 个用例：槽位与回退、规范化键与旧原始键映射、accent 哈希、禁用 / 隐藏卡、全局模式、自动套肤范围、轮换与规则、无 PNG / 非 http 放行、`observe` 记录范围）与 `BridgeStoreTest`（12 个用例：配置 / 状态 JSON 往返、批读与回退、seen 压缩与 limit、探测缓存往返 / 负缓存 / 旧版本拒绝、PNG URI 缓存失效）；共 5 个测试类 45 个用例。JVM 单测启用 `testOptions.unitTests.returnDefaultValues` 并引入真实 `org.json` 依赖。
- **清理与 lint 归零**：删除未用代码（`ArtworkCoordinator` 的 `saveHookSignatures` / `addHookSignatures` / `sameSignature`）与 9 个未用 `ic_ui_*` drawable；改用 KTX（`prefs.edit { }`、`createBitmap`、`Bitmap.scale`、`Canvas.withTranslation`、`String.toUri`）；`mipmap-anydpi-v26` 改名 `mipmap-anydpi`；清单新增 `data_extraction_rules` 排除全部云备份与设备迁移；桌面小组件状态行改为单个带 compound drawable 的 `TextView`；移除未使用的 androidTest 依赖；对 `ActivityThread` 反射与 Wallet 私有目录绝对路径两处按设计所需的用法加定向 `@SuppressLint`。`lintDebug` 现为 **0 error / 0 warning**。
- README / M0 探针指南同步：`auto-hooks.json` v3 与 `walletStamp` 语义、热路径缓存说明、「已识别卡面」去重口径。

## 0.1.14

- **界面不再展示 Hook 位点**：删除手动位点编辑器 `HookSignatureScreen.kt` 与 `ACTION_OPEN_HOOK` 快捷方式（`shortcuts.xml` / `strings.xml` 同步清理）；设置页移除「Hook 位点」分区，原「自动探测卡面入口」开关改名「自动适配卡面入口」并移入「自动化」组；状态页移除「推荐位点」卡片与「配置 Hook 位点」入口，结论 / 指标 / 检查项改为「就绪 / 待处理」等面向用户的状态，不再显示位点数、观察位点、类名与方法名；卡片页空状态、桌面小组件、时间线（`HOOK → 适配`）、设置页说明与诊断入口文案统一去掉「Hook / 位点」措辞。底层 `hookSignatures` / `suggestedSites` / `autoSites` 字段与诊断报告保留。
- **修复探测缓存部分失效时不重扫**：`WalletArtHook.install` 原先只要缓存里还剩任意一个可解析位点就整份复用；现在要求 `rawCached.isNotEmpty() && cached.size == rawCached.size` 才复用，否则重新扫描 dex 并把结果（含空列表）写回 `auto-hooks.json`，日志 `auto probe: N cached site(s) stale, rescanning`。
- **修复探测候选上限过早截断**：`AutoHookSites.probe` 改为在反射确认候选类之后才计入 `MAX_CANDIDATES = 8`，避免无法加载或不合格的候选提前占满上限。
- README / M0 探针指南同步：界面不再提供位点编辑，兜底改为直接编辑 `config.json` 的 `hookSignatures`。

## 0.1.13

- 自动探测卡面入口（默认开启，~autoImageLoaderHook~ 默认值改为 ~true~，旧配置显式 ~false~ 的保持关闭）：~AutoHookSites.probe()~ 读取 Wallet 进程 APK 的 ~classes*.dex~，按结构筛选同时具备 ~(Object) → 自身~、~(String) → 自身~ 模型 setter 与 ~ImageView~ 参数（strict）或 ~Bitmap~ / ~Drawable~ setter（relaxed）的图片请求构建器，反射确认后对其所有 Object / String setter 挂载 ~arg~ 位点（Object 在前，~context = auto~）。新增纯 Kotlin 最小 DEX 读取器 ~DexClasses.kt~（~apkPaths~ / ~findCandidates~ / ~descriptorToName~），不引入 DexKit、不在代码中固化任何混淆名。
- 探测缓存：结果写入 ~auto-hooks.json~（带探测算法版本，本轮为 version 2）；每次启动先用 ~AutoHookSites.resolves()~ 校验，Wallet 升级改名或版本不一致时自动重新扫描；Hook 只写 ~auto-hooks.json~，不改 ~config.json~。
- ~StatusInfo~ 新增 ~autoSites~；~status.json~ 记录本次挂载的自动位点；「设置 → Hook 位点 → 卡面入口位点」顶部新增只读「自动探测」列表，手动位点降级为兜底；UI 文案统一去掉「M0 探针 / 实验」字样。
- 智能位点推荐限定为内置 Glide / Coil 候选（~AutoHookSites.isBuiltinCandidate~），结构探测位点不再触发无意义的调用栈推荐。
- 实测（Wallet 26.46.1021153640）：清空手动位点、仅保留 1 张卡片映射后重开 Wallet，日志 ~auto probe: apks=32 strict=1 relaxed=1 sites=3 in 97 ms~、~auto probe candidate: pcm setters=f(Object),i(Object),g(String)~，自动挂载 ~pcm#f(Object)~、~pcm#i(Object)~、~pcm#g(String)~ 三个位点；状态页显示「已挂载 3 个卡面入口（配置 0 · 自动 3，105 ms）」，Krak 卡（MAz 卡面）正常显示 Diagonal 设计。
- 新增单元测试 ~AutoHookSitesTest~（descriptor 转换、~key~ / ~sameSignature~、~isBuiltinCandidate~）；AndroidManifest / README / 探针指南同步更新。

## 0.1.12

- UI 重构：全部页面改用 ApkUiKit 组件（`WcPageTitle`、`StyleBottomSheet`、`StyleButton`、`StyleIcon` 等）与品牌渐变 `WcBrandBrush`；新增 `WcPanel` 与共享组件；小组件背景与布局同步更新；内置 Material Symbols 矢量图标（Apache-2.0），移除旧 `ic_wc_*` 图标。
- Hook 修复：`arg` 替换适配 `android.net.Uri` 模型参数（`Uri.parse` 回填 `file://`），并识别作为 URL 的 `Uri` 实参。
- 卡面 URL 规范化：Google 图片 CDN 路径末尾的 `=w480` / `=s480-c` 尺寸后缀在匹配时被剥离，裸地址与带尺寸后缀的地址映射到同一张卡（新增单元测试）。
- 实测：Google Wallet 26.46.1021153640 使用混淆类名 `pcm#i(java.lang.Object)` 作为 Glide 模型 setter；挂载为 `arg#0 · list` 后卡面替换生效，M0 探针指南补充已验证位点与排错说明。

## 0.1.11

- 素材库 UI 重构为 ApkUiKit 组件：`SegmentedTabs` 切换来源、`StyleSearchField` 搜索、`StyleFilterChipRow` 按银行卡组织 / 卡种筛选、`ApkUiNotice` 版权提示、`ApkUiAdaptiveGrid` 双列卡片网格、`SkeletonBlock` 占位、`ApkUiErrorBlock` 重试、`EmptyState`（使用 ApkUiKit 内置 `ic_apkuikit_empty`）与 `ApkUiLoadMoreFooter` 分页。
- 素材卡片：16:10 缩略图 + 来源 `Pill` 角标 + 标题 / 发卡行 · 卡组织 · 卡种 · 国家 / BIN，点击即下载并进入编辑（下载中显示进度遮罩）。
- 卡片页同步改用 ApkUiKit 组件：`StyleSearchField` 搜索、`SegmentedTabs` 状态筛选（全部 / 已换肤 / 原图）与槽位选择（列表 / 刷卡 / 两者）、`StyleChip` 标签筛选。
- 新增素材库筛选状态：品牌（银联 / Visa / Mastercard / AMEX / JCB）与卡种（借记卡 / 信用卡 / 预付卡）单选，可与搜索叠加。

## 0.1.10

- 新增在线卡面素材库：Cardentify（`GET https://cards.no2.ac/api/cards` 全量索引，本地缓存 24h，可按名称 / 发卡行 / 品牌 / 卡种 / 国家 / BIN 过滤）与 CardArt（`GET https://cardart.cc/api/search?q=` 搜索，`w1536.webp` 起逐级回退到原图 PNG）。
- 素材库面板：来源切换、搜索、分页加载、缩略图（内存 LRU + 360px 降采样）、单张按需下载到 `files/library/`，面板固定展示个人学习交流 / 禁止商用提示。
- 选中素材后直接进入设计编辑器并作为底图（可继续亮度 / 阴影 / 打码 / 图层 / 徽标保留），入口在卡片面板「从素材库选图」与编辑器「素材库」按钮。
- 移除 ZetaCard 风格的 6 套内置模板（violet / midnight / aurora / ocean / holo / pearl）：内置模板剩 10 套自有程序化模板；默认模板改为 `gradient`，深色 / 定时 / 低电量规则改为 `builtin_carbon`（碳纤），充电规则改为 `builtin_prism`（棱镜），新卡自动套肤回退 `builtin_gradient`，推荐模板对应改为 mesh / prism / gradient。
- 新增 `CardLibraryTest`（过滤字段与文件名规则）。

## 0.1.9

- 修复 Hook 位点参数类型匹配永远失败的问题：`Class.toString()` 得到 `"class java.lang.String"`，与 `hookSignatures` 里的 `"java.lang.String"` 永不相等（手动位点同样受影响）。
- 自动位点新增 `android.net.Uri#parse(String)` 通用候选：Wallet 26.46.1021153640 已混淆 Glide/Fife，Glide/Coil 候选全部跳过，该入口可稳定挂载并完成替换。
- 实测链路：套用极光设计后 Wallet 卡片列表对应卡面立即变为本地 PNG，还原后恢复原图；`sha256(卡面 URL)` 与 Wallet Glide 磁盘缓存文件名一致。
- 位点安装日志：打印每个候选的挂载 / 跳过原因。

## 0.1.8

- 修复 KernelSU 挂载命名空间下看不到 Wallet 数据目录的问题：`RootShell` 优先使用 `su -M`（全局命名空间），不支持时回退普通 `su -c`。
- 修复 `onPackageReady` 被以关联包名（如 `com.google.android.gms`）回调导致过滤失败的问题：改为按真实进程名判定，并保证每个进程只安装一次 Hook。
- 修复设置页崩溃：`android.R.drawable` 中部分图标既非矢量也非位图，ApkUiKit `StyleIcon` 无法加载；全部替换为内置 12 个矢量图标。
- 新增运行日志：模块构造 / `onPackageReady` 进程与 UID / 安装请求，以及失败的 root 命令（截断输出）。

## 0.1.7

- 修复 `META-INF/xposed/module.prop` 被写成单行导致 LSPosed 无法解析、模块不出现在模块列表的问题（改为每行一个键值）。
- 修复首次启动崩溃：`AppearanceSettings` 改用 `remember` 持有（已持久化到 SharedPreferences），不再放进 `rememberSaveable`。
- CI 增加 `module.prop` 键值行与 `java_init.list` 的格式断言，防止再次发布无法被 LSPosed 识别的包。

## 0.1.6

- 新增图片贴纸图层：`LayerSpec.kind = "image"` + `imagePath`，编辑器「加贴纸」经 SAF 选图复制到 `files/stickers/`。
- 全部图层支持 `rotation`（0–360° 绕锚点旋转），`drawLayer` 改为 translate / rotate 绘制。
- 新增 `DesignSpec.badgeTopFraction`：原卡徽标保留高度比例可在 8%–50% 调节。
- 模板库新增 `carbon` 碳纤、`noise` 颗粒、`prism` 棱镜（共 16 套）。
- 新增应用锁（`KeyguardManager` 设备凭证验证）与防截屏（`FLAG_SECURE`）开关。
- 新增隐私素卡自定义颜色：`BridgeConfig.privacyColor` + 设置页 5 个预设色，重新生成 `__privacy.png`。
- 新增首次引导底部面板（三步上手，仅首次显示）与状态页「一键修复」「复制诊断报告」。
- 卡片页新增标签筛选行，与搜索、状态筛选叠加。

## 0.1.5

- 新增单卡隐藏：`CardDesign.hidden` 为真时仅该卡返回隐私素卡，卡片面板提供开关。
- 新增每卡多设计轮换：`CardDesign.rotateDesignIds` 按 epoch day 在选定模板间轮换，卡片面板多选 6 套经典模板并保存。
- 场景规则新增 `charging`（充电 / 充满 → Aurora）与 `low_battery`（电量 <20% → Midnight），Hook 侧读取 sysfs 电池状态。
- 卡类型识别：`ArtworkKeys.kindOf()` 在卡片列表显示 `[公交]/[票券]/[支付]` 标签，卡片面板提供推荐模板一键套用。
- 照片编辑：`DesignSpec.photoRotation` / `photoFlip`，合成器先旋转翻转再居中裁剪到卡面比例；修复不同宽高比照片被拉伸的问题。
- 编辑器新增 20 步撤销 / 重做（离散操作前入栈，滑杆在结束时入栈）。
- 文字图层新增 `typeface`（sans / serif / monospace / cursive）；新增卡面光泽 `shine` 与描边 `borderColor` / `borderWidth`。
- 导入照片后可一键用主色生成双色渐变模板。
- 新增设计管理页 `DesignManagerScreen`：引用计数、重命名、删除；设计包 JSON 导出 / 导入（id 冲突自动加后缀）。
- 模板收藏与最近使用（`StateStore.favoriteTemplates` / `recentTemplates`），编辑器模板网格优先展示。
- 状态页新增「命中趋势」Canvas 折线图（`StateStore.hitSamples`，最多 30 条采样）。

## 0.1.4

- 模板库从 6 套扩到 13 套：新增 `stripe` / `dots` / `grid` / `wave` / `diagonal` / `mesh` 程序化图案与 `gradient` 自定义双色渐变（起止色选择器 + 角度滑杆，`DesignSpec.gradientStart/End/Angle`）。
- 文字图层支持粗体、阴影与左 / 中 / 右对齐（`LayerSpec.bold/shadow/align`）；卡名叠加带阴影。
- 新增局部打码：`DesignSpec.mosaicRects` + 合成器 `pixelateRegion()` 块状马赛克，编辑器可增删并调节位置与尺寸。
- 编辑器支持「预览原图」切换，对比原卡与合成结果。
- 场景规则升级：`SkinRule` 增加 `daysMask` 与 `windows`；新增「周末定时换肤」（`schedule_weekend`），跨午夜窗口按起始日判定星期。
- 新增设计版本历史与回退：`CardDesign.history` 保留最近 5 次映射，卡片页「回退」调用 `coordinator.rollback()`。
- 新增卡片标签（`CardDesign.tag`，参与搜索）与批量套用面板（先选模板与槽位）。
- 新增自动本地备份：`StateStore.writeBackup()` 写入 `Download/WalletCanvas/backups/` 并保留最近 10 份，默认开启。
- 新增 App 快捷方式（隐私素卡 / 卡片页 / Hook 位点）、桌面小组件 `StatusWidgetProvider`、深链 `walletcanvas://recipe?data=...` 导入配方。
- 状态页新增「重启 Wallet」与「清空已识别 URL」。

## 0.1.3

- 新增智能位点推荐：自动位点命中已映射 URL 时读取调用栈，反推 Wallet 包下首个栈帧的方法签名写入 `status.json` 的 `suggestedSites`，状态页可单个或全部采用。
- 新增原卡保留换肤：新增 `INTERNET` 权限，编辑器下载原卡图到私有目录；合成时原图作 alpha mask 保留圆角，顶部 24% 裁剪为徽标叠回（`DesignSpec.originalPath` / `preserveOriginalBadge`）。
- 图层升级为真实绘制：`LayerSpec` 支持 `text` / `shape` / `dot`，可调位置、缩放、透明度、颜色与字号；编辑器支持增删与选中编辑，配方 JSON 同步图层。
- 新增照片主色提取与叠加：导入照片时统计主色，`DesignSpec.tintColor` 驱动右下角半透明主色渐变。
- 场景规则扩展：新增 `schedule`（22:00–07:00）与 `daily_rotate`（按日期轮换 6 套内置设计），设置页可开关。
- 新增卡面导出到相册与系统分享（MediaStore）。
- 新增文件级备份导出 / 导入（SAF JSON，整体替换配置并重启 Wallet）。
- `OneShotExporter` 改为 root shell 实现（`cp -p` 备份、stdin 写回、支持 `restore`），设置页新增「单次写入缓存（OneShot）」界面入口。
- 卡片页新增搜索与筛选（全部 / 已换肤 / 原图）；状态页新增「分享诊断报告」。

## 0.1.2

- 新增设计编辑器：照片导入（SAF，复制到私有目录）、6 套模板切换、亮度 / 阴影 / 卡名文字、实时预览、设计配方复制与粘贴（剪贴板 JSON）。
- 支持列表 / 刷卡 / 两者三个槽位；位点编辑器新增 `context` 字段，可显式指定 `list` / `tap` / `auto`。
- 新增深色自动换肤：`rules` 的 `dark_mode` 规则在 Hook 进程内按系统夜间模式切换内置 Midnight 设计。
- 新增相似卡防混淆色标：`DesignSpec.accentFromCard` 按卡片 SHA-256 派生右上角胶囊色标，作品文件名通过 `ArtworkKeys.artworkHash()` 同时混入卡片 key。
- 新增快捷设置磁贴 `PrivacyTileService`，一键切换隐私素卡。
- 新增自愈巡检 `ArtworkCoordinator.selfHeal()`：打开应用时（开关开启）或手动触发，校验并重新生成缺失的卡面图片。
- 状态页新增 Wallet 更新告警（记录上次生效版本，版本变化且位点为 0 时提示）与位点命中统计（`resolveCount` / `hitCount` / `lastResolve`，节流写入 `status.json`）。
- 单元测试扩充到 9 个用例（`artworkHash` 稳定性与按卡区分）。

## 0.1.1

- 修复写入通道：`su` 写文件改为 stdin 管道（`cat` / `base64 -d`），避免 Linux 单参数 128 KB 上限，并修正卡面 PNG 被写成 Base64 文本的问题。
- 修复主线程阻塞：状态 / 卡片 / 设置页的 `su` 读取改为 `Dispatchers.IO` 异步加载，套用、还原、保存位点、隐私素卡等写操作全部移出主线程，并加 busy 防重复点击。
- 优化 Hook 热路径：`resolve()` 缓存 `config.json` 快照（按文件 stamp 失效），同一 URL 的重复观察按 10 分钟冷却合并，`seen.json` 超限自动压缩。
- 卡身份改用规范化 URL（保留尺寸参数、丢弃 token / 签名）的 sha256，原始 URL 摘要作为兼容回退；签名轮换不再导致映射失效。
- 修复非 String 参数强制替换风险：`adaptArg` 无法安全适配时保留原参数放行；URL 参数入口未命中时直接调用原方法，不再扫描其余参数。
- 新增「新卡自动套肤」Hook 侧回退（内置 `builtin_violet` 设计），不依赖 App 常驻；自动位点上下文不参与回退。
- 新增实验性「自动探测图片加载入口」开关：尝试 Hook Glide / Coil 常见加载入口，免填混淆类名；状态消息区分配置位点与自动位点数量。
- 单元测试扩充到 7 个用例（`canonicalize`、签名轮换、自动位点去重等）。

## 0.1.0

- 初始化 WalletCanvas LSPosed 模块工程（包名 `io.github.uuapi.walletcanvas`，libxposed API 102）。
- 实现效果级去重架构：唯一 `ArtworkResponder.resolve()` 决策点 + 四文件跨进程桥 + `ArtworkCoordinator` 唯一写入口。
- 实现配置驱动的 URL 入口 Hook 安装器、自适应位点缓存与异步限时注入。
- 实现唯一图像合成管线（Lanczos3 + sRGB 线性光重采样、原卡 alpha mask、6 套内置设计）。
- 实现 OneShot 临时 root 兼容出口（保留 inode / uid / gid / mode / SELinux 标签）。
- 实现 ApkUiKit 四页签 UI（状态 / 卡片 / 时间线 / 设置），默认 COUI 皮肤，支持四皮肤实时切换。
- 实现 M0 Hook 位点编辑器、一键隐私素卡、批量套用、配置备份与还原全部原图。
- 接入 `uuapi/apkautosign@v1` 签名与 Xposed 入口完整性断言；通过单测、Lint 与 Debug/Release 构建。
