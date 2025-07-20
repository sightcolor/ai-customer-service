
### **AI 客服系统 - Day 1 工作内容汇总**

日期: 2025年7月19日



#### **一、 今日核心进度概览**

今日已成功完成项目的初始架构搭建及核心功能的贯通。系统现已具备**安全可靠的用户认证体系**、与大语言模型（Ollama）交互的**可中断SSE流式输出**能力，并完成了初步的**聊天历史记录管理**功能。整体进度已按计划推进至 **API 接口文档的 4.2 章节**，为后续功能的迭代奠定了坚实基础。

#### **二、 详细完成内容**

##### **1. 项目基础架构搭建**

-   **项目初始化**: 基于 **Spring Boot 2.7.18** + **Java 8** 创建了项目骨架。
    
-   **依赖集成**: 引入并配置了 `spring-boot-starter-web`, `spring-boot-starter-security`, `mybatis-plus-boot-starter`, `mysql-connector-java`, `jjwt`, `redis` 等核心依赖。
    
-   **分层结构**: 建立了清晰的 Controller / Service / Mapper / Module 的分层结构，符合技术方案设计。
    
-   **数据库集成**:
    
    -   完成了 **MySQL** 的集成与配置，并引入 **HikariCP** 连接池。
        
    -   设计并创建了 `user` (用户表) 和 `chat_history` (聊天记录表)。
        
    -   集成了 **MyBatis-Plus**，实现了数据访问层的基本 CRUD 能力。
        

##### **2. 用户认证与授权模块 (API 模块 1 & 2)**

-   **安全框架**: 整合 **Spring Security** 与 **JWT**，构建了无状态的认证授权体系。
    
-   **核心接口实现**:
    
    -   `POST /auth/register`：实现用户注册逻辑，密码使用 Spring Security 的 **PasswordEncoder** 加密存储。
        
    -   `POST /auth/login`：实现用户登录逻辑，验证成功后生成并返回 JWT。
        
    -   `GET /users/me`：允许认证用户获取自身信息。
        
-   **全局拦截**: 配置了 JWT 认证过滤器，成功保护了需要登录才能访问的核心接口。
    

##### **3. 核心聊天功能 (API 模块 3)**

-   **SSE 流式输出**:
    
    -   实现了核心接口 `POST /chat/completions`，利用 Spring MVC 的 `SseEmitter` 实现了与客户端的 **Server-Sent Events** 长连接。
        
    -   实现了答案的实时、逐字流式返回，极大提升了用户体验。
        
-   **Ollama 模型调用**:
    
    -   封装了 `OllamaClient`，使用 `RestTemplate` 调用本地部署的 Ollama 服务 (`/api/chat`)，并成功处理其流式响应 (`stream=true`)。
        
-   **可中断的流式输出**: 设计并预留了停止流式生成的逻辑，用户可主动中断正在进行的回答，后端能正确捕获并关闭 `SseEmitter` 连接，释放资源。
    
-   **上下文管理**: 初步实现了基于 **Redis** 的多轮对话管理。每次请求时，会加载最近的对话历史，与新问题一同构建成 Prompt，实现了有状态的对话。
    
-   **异步持久化**: 对话完成后，通过 `@Async` 异步线程池将完整的问答记录存入 MySQL 数据库，避免阻塞主流程，保证了接口的快速响应。
    

下面是已实现的**核心流式聊天流程**图：



```mermaid
sequenceDiagram
    participant Client as 客户端
    participant SecurityFilter as JWT认证过滤器
    participant ChatController as 聊天接口
    participant ChatService as 聊天服务
    participant OllamaClient as Ollama客户端
    participant AsyncTask as 异步任务

    Client->>SecurityFilter: POST /chat/completions (携带JWT)
    SecurityFilter->>SecurityFilter: 验证JWT
    SecurityFilter->>ChatController: 验证通过，放行请求
    ChatController->>ChatController: 创建 SseEmitter 并返回给客户端
    Note right of Client: 建立长连接，等待事件

    ChatController->>ChatService: streamChat(prompt, userId)
    ChatService->>ChatService: 从Redis加载会话历史
    ChatService->>OllamaClient: 构建Prompt，调用Ollama API (stream=true)
    OllamaClient-->>ChatService: 返回流式响应 (InputStream)

    loop 逐块读取和发送
        ChatService->>ChatService: 读取一小块数据
        ChatService-->>ChatController: 将数据块通过回调发送
        Controller->>Client: SseEmitter.send(data)
    end

    ChatService->>ChatService: 流结束，关闭资源
    Controller->>Client: SseEmitter.complete()

    Note left of AsyncTask: 主流程结束后...
    ChatService->>AsyncTask: 异步保存完整对话到MySQL
```

##### **4. 历史记录管理 (API 模块 4.1 & 4.2)**

-   **会话列表查询**: 实现了 `GET /history/sessions` 接口，允许用户分页查询自己的历史对话会话列表。
    
-   **会话详情查询**: 实现了 `GET /history/sessions/{sessionId}` 接口，允许用户获取特定会话的全部问答记录。
    

#### **三、 明日计划**

明日的核心目标是 **完成所有剩余API的开发** 并 **集成关键中间件**，从而构建一个功能完整且具备良好性能和扩展性的系统。

1.  **全面完成API接口功能**:
    
    -   **完善历史记录模块**: 完成剩余的全部接口，包括：
        
        -   `DELETE /history/{historyId}`: 删除单条记录。
            
        -   `DELETE /history/sessions/{sessionId}`: 删除整个会话。
            
        -   `POST /history/{historyId}/feedback`: 实现点赞/点踩反馈。
            
        -   `POST /history/{historyId}/regenerate`: 实现回答的重新生成。
            
    -   **启动并完成后台管理模块**:
        
        -   开发 `POST /admin/knowledge/upload` 接口，并重点关注其背后的异步处理流程。
            
        -   实现配套的 `GET /admin/knowledge` (查询列表) 和 `DELETE /admin/knowledge/{documentId}` (删除文档) 等接口。
            
2.  **集成核心中间件，提升系统性能与扩展性**:
    
    -   **引入Redis问答缓存**: 针对高频问题，设计并实现基于 Redis 的缓存策略（Cache-Aside），直接从缓存返回答案，以降低LLM调用开销。
        
    -   **集成消息队列 (MQ)**: 集成 RabbitMQ 或 RocketMQ，将知识库文档上传后的解析、向量化等耗时操作，通过消息队列进行异步解耦处理，提升后台任务的可靠性和系统的响应速度。