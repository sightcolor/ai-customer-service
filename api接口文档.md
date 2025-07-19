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


#### **5.2 查询知识库文档列表**

-   **GET /admin/knowledge**

-   **描述**: 分页查询已上传的知识库文档。

-   **查询参数**: pageNum, pageSize。

-   **响应**:

    -   200 OK: 返回文档列表，包含文件名、状态（处理中/成功/失败）、上传时间等。


#### **5.3 查询指定任务状态**

-   **GET /admin/knowledge/tasks/{taskId}**

-   **描述**: 查询某个上传任务的处理状态。

-   **路径参数**: taskId (string, required)。

-   **响应**:

    -   200 OK: 返回任务状态。


#### **5.4 删除知识库文档**

-   **DELETE /admin/knowledge/{documentId}**

-   **描述**: 删除一个已处理的知识库文档及其相关数据。

-   **路径参数**: documentId (long, required)。

-   **响应**:

    -   204 No Content: 删除成功。