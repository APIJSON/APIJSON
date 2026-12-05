# APIJSON 事务控制说明

本文说明 Java ORM 中 `AbstractParser` 的默认事务流程。前端不需要为请求增加 `transaction` 开关；事务由后端解析器和 SQL 执行器控制。

## 默认行为

`GET`、`HEAD`、`GETS`、`HEADS` 属于查询方法，不开启写事务，解析失败时也不走写事务回滚。

`POST`、`PUT`、`DELETE`、`CRUD` 等更新方法默认使用 `Connection.TRANSACTION_REPEATABLE_READ`。可以在创建解析器后通过 `setTransactionIsolation(...)` 调整隔离级别。

一次请求的主要顺序是：

1. `onBegin()`：查询方法直接返回，其他方法调用 `begin(getTransactionIsolation())`。
2. `onObjectParse(...)`：解析请求并执行 SQL。
3. 解析正常结束后调用 `onCommit()`。
4. 解析或远程函数抛出异常时调用 `onRollback()`，随后把异常写入错误响应。

因此，通用增删改接口通常不需要手动提交或回滚。远程函数抛出异常即可让请求进入回滚流程；如果业务代码捕获了异常并希望回滚，应继续抛出异常，或显式调用 `rollback()`，不要在吞掉异常后仍按成功流程返回。

## 自定义事务钩子

可以在自定义 `Parser` 中重写以下方法：

- `onBegin()`：请求开始时的钩子。
- `onCommit()`：请求解析成功后的提交钩子。
- `onRollback()`：请求解析失败后的回滚钩子。
- `begin(int)`、`commit()`、`rollback()`、`rollback(Savepoint)`：底层分别委托给当前 `SQLExecutor`。

重写 `onBegin()`、`onCommit()` 或 `onRollback()` 时，通常应调用 `super` 保留默认事务行为。`commit()` 和 `rollback()` 会向当前执行器管理的连接下发对应操作；多数据源场景下，执行器会遍历其连接映射。

如果只需要调整隔离级别，优先调用 `setTransactionIsolation(...)`，不必重写整个提交流程。

## 示例项目

以下 Demo 的通用增删改接口已经接入上述默认流程：

- [APIJSON-Java-Server](https://github.com/APIJSON/APIJSON-Demo/tree/master/APIJSON-Java-Server)
- [APIJSON-Demo 仓库](https://github.com/APIJSON/APIJSON-Demo)

相关讨论：

- [事务介绍与自定义入口（issue #674）](https://github.com/APIJSON/APIJSON/issues/674)
- [远程函数与事务（issue #531）](https://github.com/Tencent/APIJSON/issues/531)
- [手动提交、回滚相关讨论（issue #572）](https://github.com/Tencent/APIJSON/issues/572)

本文行为依据当前 `AbstractParser`、`AbstractSQLExecutor` 和 `RequestMethod` 实现整理。不同版本或自定义解析器如果重写了这些方法，应以项目中的实际实现为准。
