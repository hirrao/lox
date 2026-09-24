# klox Kotlin 惯用法与异常审查

审查基线：`bb41a86`。范围：当前 `klox/src/main/kotlin` 源码。

本次仅进行 Kotlin 惯用法整理、空值处理修正和异常诊断改进；不改变运算规则、解析优先级、作用域算法或实现继承。下列结论依据源码检查及本次运行结果。

## 已修改

| 位置 | 原问题 | 本次处理 |
| --- | --- | --- |
| `parser/Environment.kt` | 可空值 Map 上使用 `getOrElse`：已定义的 `nil` 也执行 fallback，导致错误寻找外层变量或报未定义 | 先检查键是否存在，再读取值；保留 `nil` 与未定义的区别 |
| `interpreter/LoxClass.kt` | 字段 Map 同样将 `nil` 当缺失，可能报未定义或错误绑定同名方法 | 先检查字段键，再查方法 |
| `parser/Environment.kt` | `enclosing!!` 在环境链不足时只给 NPE；负深度没有明确约束 | 使用 `require` / `checkNotNull`，报告非法深度与环境链不足。它们仍表示内部调用错误，不伪装成用户语法错误 |
| `scanner/Scanner.kt` | `Char.isDigit()` 接受的 Unicode 数字不一定能被 `toDouble()` 解析，可能抛出 `NumberFormatException` | `toDoubleOrNull()` 配合现有词法错误通道；不额外扩展数字语法 |
| `interpreter/Interpreter.kt` | 已被 parser 接受的 `super` 执行到 `TODO()`，抛出未捕获的 `NotImplementedError` | 明确抛 `LoxRuntimeError`，CLI 返回 70；仍不支持继承 |
| `Interpreter` / `AstPrinter` | `TODO()` 无法说明空节点或不支持的 AST 类型 | 明确非法状态或不支持参数的异常信息；不增加 AST 打印功能 |
| `Interpreter.locals` | 深度声明成 `Int?`，但写入的一定是非空 `Int` | 改为 `MutableMap<Expressions, Int>` 的类型推断；查找结果仍可空 |
| `Interpreter` 类方法构建 | 手动创建 Map 并逐项赋值 | 使用 `associate`；重复方法名仍保留最后一个定义 |
| `LoxClass` | 只读取方法却要求 `MutableMap`，Java 风格 `getOrDefault(name, null)` | 接收 `Map`，使用 `methods[name]` 与表达式 getter。只读接口不等于深度不可变 |
| `Environment` / `LoxInstance` / `Scanner` | 内部可变存储或扫描游标公开 | 收窄为 `private`；仓库调用方通过原有操作函数访问 |
| `Parser` / `Resolver` / `Scanner` | 冗余集合类型和 Java 集合构造器 | 使用 `mutableListOf` / `mutableMapOf` 与类型推断 |
| `Resolver` / `Interpreter` | 多处显式可空判断与调用 | 使用 `?.let` 和函数引用；保持调用顺序 |
| `Lox` | 初始化逻辑分散、枚举使用引用相等 | `Interpreter().apply { ... }`，枚举使用 `==` |
| `NativeFunctions` | `print` 与 `println` 重复格式化，扩展函数内嵌多余的 `with(this)` | 提取可空接收者扩展函数，去掉多余作用域；保留两者换行差异及数字输出规则 |
| `AstPrinter` | `map` 后 `reduce` 反复拼接前缀字符串 | 使用 `joinToString(transform = ::printAst)`，保持现有支持节点的输出 |
| `Return` / `LoxRuntimeError` | 异常定义成 `data class`，自动生成复制、解构和结构相等，不契合异常实例用途 | 普通 `class`；保留异常消息、token 和 Return 禁用堆栈的设置 |
| `Resolver.FunctionType` | 枚举成员 `AnonymousFunction` 命名与其他成员不一致 | 改为 `ANONYMOUS_FUNCTION` |

### 保留的合理 Kotlin 写法

有状态的扫描和递归下降解析适合使用 `while`，不强制换成 Sequence、递归或 `fold`。智能转换后的 `if`、现有 `map`、`forEachIndexed`、sealed 类型和运算符重载均可合理保留。AST 节点继续使用普通 class：`locals` 按节点身份记录解析深度，不能为追求语法糖随意改成结构相等的 data class。数值运算已有类型检查，不将其后的转换误判为无保护强转。

## 已确认但未修改的逻辑缺陷

以下例子均通过本次生成的 CLI 实际运行。修复这些问题会改变解释器实际语义，因此按本次范围只记录。

| 位置 | 最小复现 | 当前结果与原因 |
| --- | --- | --- |
| `Interpreter.evaluate` 的 Unary/BANG | `println(!true);` | 输出 `true`；直接返回 truthiness，遗漏取反 |
| `Interpreter.evaluate` 的 Logical | `println(false or 7); println(false and 7);` | 依次输出 `false`、`7`；判断的是 `expr.left` AST 对象，而不是求值后的 `left` |
| `Parser.or` / `and` | `println(true and true and false);` | 语法错误、退出 65；循环内直接返回第一个二元逻辑节点，后续运算符未消费 |
| `Scanner.isAlphaNumeric` | `var a1 = 1;` | 语法错误、退出 65；谓词重复判断字母而未包括数字 |
| `LoxFunction.call` / `LoxAnonymousFunction.call` 与 Resolver | `fun echo(x) { return x; } println(echo(7));` | 输出 `nil`；参数环境外又执行 Block，新建一层环境，和解析器记录的距离不一致 |
| `Resolver.resolveLocal` | `{ var a = "outer"; { var a = "inner"; println(a); } }` | 输出 `outer`；找到最近定义后继续遍历，外层命中覆盖解析深度 |
| `Resolver` 的 Class 分支 | `{ class C {} println(C); }` | 报读取自身初始化变量、退出 65；`define` 在 `this` 作用域中执行，外层类名仍为未初始化 |
| `Resolver` 的 Return 分支 | `class C { init() { return; } }` | 报初始化器返回值、退出 65；即使 return 不带值也报错 |
| `LoxFunction.call` 的正常返回路径 | `class C { init() {} } println(C().init());` | 输出 `nil`；只有 catch Return 路径返回 this，正常结束路径直接返回 null |
| `NativeFunctions` 数字格式化 | `println(2147483648);` | 输出 `2147483647`；整值 Double 转 Int 被截到范围上限 |

另外，通过源码确认：`Statements.Class.superclass` 未被 Resolver / Interpreter 处理，因此继承声明并没有完整实现；调用上限为 `MAX_PARAMETERS = 32`，声明参数上限却为 255；`locals` 长期持有 AST 节点，长期 REPL 存在内存增长风险。`runFile` 的文件读取异常目前仍直接传播，尚未设计文件错误的 CLI 提示与退出码。本次不扩展这些行为。

## 验证

执行：`cd klox && bash gradlew test spotlessCheck installDist --offline`。

- **12 个测试通过**，失败 0、错误 0；覆盖 nil 变量/字段、同名方法遮蔽、缺失名称、环境深度、Unicode 数字、普通数字、super 错误通道、AST 打印及原生输出格式。
- `spotlessCheck` 通过；`git diff --check` 通过。
- CLI 验证 `var value = nil; println(value);` 和 nil 字段读取正常输出 `nil`、退出 0。
- CLI 验证 `super.method();` 返回带行号的运行时错误、退出 70，不再泄漏 `NotImplementedError` 堆栈。
- 上表语义缺陷通过独立临时脚本复现，没有将这些错误结果固化为永久测试约定。

测试和上述验证不能代表所有语言功能正确；已知语义缺陷仍存在。Gradle 在本机 JDK 25 上输出 native-access 提示，但构建成功。
