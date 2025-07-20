### **AI客服系统 - API接口文档 **
**版本**：1.0
**基地址 (Base URL)**: /api  
**认证方式**: JWT (通过 Authorization: Bearer <token> 请求头传递)

----------

### **1. 认证模块 (/auth)**

**职责**: 处理用户身份认证，无需JWT。

#### **1.1 用户注册**

-   **POST /auth/register**

-   **描述**: 创建新用户账户。

-   **请求体** (application/json):


    ```json
    {
      "username": "string (required, 3-20 chars)",
      "password": "string (required, 6-20 chars)"
    }
    ```



-   **响应**:

    -   201 Created: 注册成功。

    -   400 Bad Request: 参数校验失败。

    -   409 Conflict: 用户名已存在。


#### **1.2 用户登录**

-   **POST /auth/login**

-   **描述**: 用户登录，获取JWT。

-   **请求体** (application/json):

    ```json
    {
      "username": "string (required)",
      "password": "string (required)"
    }
    ```

-   **响应**:

    -   200 OK: 登录成功，返回token。


        ```json
        {
          "code": 200, "message": "登录成功",
          "data": { "token": "ey...", "tokenHead": "Bearer " }
        }
        ```
        

        
    -   401 Unauthorized: 凭据错误。


----------

### **2. 用户模块 (/users)**

**职责**: 管理当前登录用户的信息，需要JWT。

#### **2.1 获取当前用户信息**

-   **GET /users/me**

-   **描述**: 获取当前登录用户的详细信息。

-   **响应**:

    -   200 OK:
        ```json
        {
          "code": 200, "message": "查询成功",
          "data": { "userId": 101, "username": "testuser", "roles": ["USER"] }
        }
        ```

    -   401 Unauthorized: 未认证。


#### **2.2 修改密码**

-   **PUT /users/password**

-   **描述**: 用户修改自己的密码。

-   **请求体** (application/json):


    ```json
    {
      "oldPassword": "string (required)",
      "newPassword": "string (required, 6-20 chars)"
    }
    ```


-   **响应**:

    -   200 OK: 修改成功。

    -   400 Bad Request: 新密码格式不符或旧密码错误。

    -   401 Unauthorized: 未认证。


----------

### **3. 聊天核心模块 (/chat)**

**职责**: 处理AI聊天交互，需要JWT。

#### **3.1 发起流式聊天**

-   **POST /chat/completions**

-   **描述**: **核心接口**。发起提问，以SSE流式接收回答。

-   **请求体** (application/json):

    ```json
    {
      "prompt": "string (required)",
      "sessionId": "string (optional, a UUID is recommended)"
    }
    ```

-   **响应**:

    -   200 OK (Content-Type: text/event-stream):


        ```code
        data: {"type": "CHUNK", "content": "部分内容", "sessionId": "...", "historyId": 123}
        ...
        data: {"type": "DONE", "content": null, "sessionId": "...", "historyId": 123}
        ```
        
        -   **注意**: 在第一个CHUNK中就返回historyId，便于前端后续进行反馈等操作。
            
    -   401 Unauthorized: 未认证。
        
    -   503 Service Unavailable: LLM服务不可用。


#### **3.2 停止流式生成**

-   **POST /chat/completions/{sessionId}/stop**

-   **描述**: 用户主动停止某个正在进行的流式回答。

-   **路径参数**: sessionId (string, required): 目标会话ID。

-   **响应**:

    -   200 OK: 成功发送停止信号。

    -   404 Not Found: 指定的会话ID不存在或已结束。


----------

### **4. 历史记录与反馈模块 (/history)**

**职责**: 管理和查询聊天历史，需要JWT。

#### **4.1 按会话分组查询**

-   **GET /history/sessions**

-   **描述**: 分页获取当前用户的对话会话列表，通常按最新会话排序。

-   **查询参数**: pageNum (int, default 1), pageSize (int, default 20)。

-   **响应**:

    -   200 OK:

        ``` json
        {
          "code": 200, "message": "查询成功",
          "data": {
            "total": 5,
            "list": [
              { "sessionId": "uuid-1", "title": "关于Java快排的讨论", "lastUpdateTime": "..." },
              { "sessionId": "uuid-2", "title": "SQL查询技巧", "lastUpdateTime": "..." }
            ]
          }
        }
        ```


        -   title: 后端可以根据会话的第一句提问自动生成一个标题。


#### **4.2 查询指定会话的完整记录**

-   **GET /history/sessions/{sessionId}**

-   **描述**: 获取某个特定会话的所有问答对。

-   **路径参数**: sessionId (string, required)。

-   **响应**:

    -   200 OK: 返回该会话下的所有历史记录数组。


#### **4.3 删除单条历史记录**

-   **DELETE /history/{historyId}**

-   **描述**: 删除一条指定的问答记录。

-   **路径参数**: historyId (long, required)。

-   **响应**:

    -   204 No Content: 删除成功。

    -   403 Forbidden: 试图删除不属于自己的记录。

    -   404 Not Found: 记录不存在。


#### **4.4 删除整个会话**

-   **DELETE /history/sessions/{sessionId}**

-   **描述**: 删除一个完整对话会话的所有记录。

-   **路径参数**: sessionId (string, required)。

-   **响应**:

    -   204 No Content: 删除成功。


#### **4.5 对回答进行反馈**（可选，但是时间紧张回头有空做）

-   **POST /history/{historyId}/feedback**

-   **描述**: 用户对AI的某次回答进行点赞或点踩。

-   **路径参数**: historyId (long, required)。

-   **请求体** (application/json):

    ```json
    {
      "rating": "string (required, 'like' or 'dislike')"
    }
    ```


-   **响应**:

    -   200 OK: 反馈已收到。


#### **4.6 重新生成回答**(可选 时间偏紧张 有时间再做)

-   **POST /history/{historyId}/regenerate**

-   **描述**: 请求AI针对同一问题重新生成一次回答。此接口行为与/chat/completions类似，会返回SSE流。

-   **路径参数**: historyId (long, required): 指明要对哪个历史问题的prompt进行重生成。

-   **响应**:

    -   同 3.1 发起流式聊天。


----------

### **5. 管理后台模块 (/admin)**

**职责**: 系统管理功能，需要管理员角色（在JWT中体现）。

#### **5.1 上传知识库文档**

-   **POST /admin/knowledge/upload**

-   **描述**: 上传知识库文件，后台异步处理。

-   **请求体**: multipart/form-data, name=file。

-   **响应**:

    -   202 Accepted: 文件已接收，返回任务ID。

        ```json
        { "code": 202, "message": "文件处理中", "data": { "taskId": "..." } }
        ```


    -   403 Forbidden: 非管理员。


#### **5.2 分页查询知识条目**

-   **GET /admin/knowledge**

-   **描述**: 分页查询知识库中的所有条目，支持按问题或关键词进行模糊搜索，便于管理员浏览和检索。

-   **查询参数**:
    -   pageNum (int, optional, default: 1): 请求的页码，从1开始。
    -   pageSize (int, optional, default: 10): 每页显示的条目数量。
    -   keyword (string, optional): 搜索关键词。系统将在question和keywords字段中同时进行模糊匹配。

-   **响应**:
    -   200 OK: 成功，返回一个包含分页信息和数据列表的对象。
        ```json
        {
          "code": 200,
          "message": "查询成功",
          "data": {
            "total": 125,
            "list": [
              {
                "id": 1,
                "question": "公司的报销流程是怎样的？",
                "answer": "请将电子发票或纸质发票的扫描件粘贴在公司的电子报销单上...",
                "keywords": "报销,发票,财务",
                "createTime": "2025-07-20 10:00:00",
                "updateTime": "2025-07-20 10:00:00"
              },
              {
                "id": 2,
                "question": "如何申请年假？",
                "answer": "申请年假请登录公司HR系统...",
                "keywords": "年假,休假,请假",
                "createTime": "2025-07-20 10:05:00",
                "updateTime": "2025-07-20 10:05:00"
              }
            ]
          }
        }
        ```
    -   403 Forbidden: 非管理员访问。


#### **5.3 新增知识条目**

-   **POST /admin/knowledge**

-   **描述**: 手动创建一条新的知识记录。系统会自动计算内容的哈希值以防止内容完全相同的知识被重复创建。

-   **请求体**: application/json
    ```json
    {
      "question": "公司提供哪些员工福利？",
      "answer": "公司提供五险一金、年度体检、节日礼品和带薪年假。",
      "keywords": "福利,体检,礼品,年假"
    }
    ```

-   **响应**:
    -   201 Created: 创建成功，返回新创建的知识条目的完整信息（包含ID和时间戳）。
    -   400 Bad Request: 请求体校验失败（如question或answer字段缺失）。
    -   409 Conflict: 内容与已存在的知识条目完全相同（基于哈希值判断）。


#### **5.4 修改知识条目**

-   **PUT /admin/knowledge/{id}**

-   **描述**: 完整更新指定ID的知识条目。

-   **路径参数**:
    -   id (long, required): 需要更新的知识条目的ID。

-   **请求体**: application/json
    ```json
    {
      "question": "更新后的员工福利政策是什么？",
      "answer": "更新后的福利包括五险一金、补充医疗保险、年度体检、节日礼品和更长的带薪年假。",
      "keywords": "福利,更新,补充医疗"
    }
    ```

-   **响应**:
    -   200 OK: 更新成功，返回更新后的知识条目的完整信息。
    -   400 Bad Request: 请求体校验失败。
    -   404 Not Found: 指定ID的知识条目不存在。


#### **5.5 删除知识条目**

-   **DELETE /admin/knowledge/{id}**

-   **描述**: 根据ID永久删除一条知识记录。此操作会触发缓存更新。

-   **路径参数**:
    -   id (long, required): 需要删除的知识条目的ID。

-   **响应**:
    -   204 No Content: 删除成功，响应体为空。
    -   403 Forbidden: 非管理员访问。
    -   404 Not Found: 指定ID的知识条目不存在。