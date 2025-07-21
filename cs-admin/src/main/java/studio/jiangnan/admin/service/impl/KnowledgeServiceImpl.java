package studio.jiangnan.admin.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;
import studio.jiangnan.admin.domain.KnowledgeBase;
import studio.jiangnan.common.domain.KnowledgeEntry;
import studio.jiangnan.admin.dto.KnowledgeCreateDTO;
import studio.jiangnan.admin.dto.KnowledgeFileMessage;
import studio.jiangnan.admin.dto.KnowledgeUpdateDTO;
import studio.jiangnan.admin.mapper.KnowledgeMapper;
import studio.jiangnan.admin.service.IKnowledgeService;
import studio.jiangnan.common.core.PageVO;
import studio.jiangnan.common.exception.ServiceException;
import studio.jiangnan.common.utils.HashUtils;
import studio.jiangnan.admin.config.RabbitMQConfig;



import javax.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class KnowledgeServiceImpl implements IKnowledgeService {

    private final KnowledgeMapper knowledgeMapper;
    private final ObjectMapper objectMapper;

    // 注入RabbitTemplate，这是Spring提供的发送MQ消息的工具
    private final RabbitTemplate rabbitTemplate;

    // 内存缓存，用于高性能检索
    private List<KnowledgeEntry> knowledgeCache;

    @PostConstruct
    @Override
    public void init() {
        this.loadKnowledgeFromDb();
    }

    @Override
    public Optional<String> search(String userQuestion, Long userId) {
        if (CollectionUtils.isEmpty(knowledgeCache) || !StringUtils.hasText(userQuestion)) {
            return Optional.empty();
        }

        // 检索逻辑依然从高性能的内存缓存中进行
        for (KnowledgeEntry entry : knowledgeCache) {
            if (entry.getKeywords() == null) continue;
            String[] keywords = entry.getKeywords().split(",");
            for (String keyword : keywords) {
                if (userQuestion.contains(keyword.trim())) {
                    log.info("用户问题 '{}' 命中关键词 '{}'，找到知识：'{}'", userQuestion, keyword.trim(), entry.getQuestion());
                    return Optional.of(entry.getAnswer());
                }
            }
        }
        return Optional.empty();
    }

    @Override
    public void reloadKnowledgeBase() {
        log.info("触发知识库热重载...");
        this.loadKnowledgeFromDb();
    }

//    @Override
//    @Transactional // 保证整个文件处理及后续操作的原子性
//    public String processKnowledgeFile(MultipartFile file) {
//        AtomicInteger addedCount = new AtomicInteger(0);
//        AtomicInteger skippedCount = new AtomicInteger(0);
//
//        // 1. 解析文件并去重入库
//        try (InputStream inputStream = file.getInputStream()) {
//            List<KnowledgeEntry> entriesFromFile = objectMapper.readValue(inputStream, new TypeReference<List<KnowledgeEntry>>() {});
//
//            for (KnowledgeEntry entry : entriesFromFile) {
//                if (!StringUtils.hasText(entry.getQuestion()) || !StringUtils.hasText(entry.getAnswer())) {
//                    skippedCount.incrementAndGet();
//                    log.warn("跳过一条无效记录：问题或答案为空。");
//                    continue;
//                }
//
//                String hash = HashUtils.sha256(entry.getQuestion() + entry.getAnswer());
//
//                if (knowledgeMapper.countByDocumentHash(hash) > 0) {
//                    skippedCount.incrementAndGet();
//                } else {
//                    KnowledgeBase dbEntry = new KnowledgeBase();
//                    dbEntry.setQuestion(entry.getQuestion());
//                    dbEntry.setAnswer(entry.getAnswer());
//                    dbEntry.setKeywords(entry.getKeywords());
//                    dbEntry.setDocumentHash(hash);
//                    dbEntry.setCreateTime(LocalDateTime.now());
//                    dbEntry.setUpdateTime(LocalDateTime.now());
//
//                    knowledgeMapper.insert(dbEntry);
//                    addedCount.incrementAndGet();
//                }
//            }
//        } catch (Exception e) {
//            log.error("处理上传的知识库文件时发生严重错误！", e);
//            throw new RuntimeException("处理知识库文件失败，操作已回滚。", e);
//        }
//
//        // 2. 如果有新数据加入，则触发缓存热更新
//        if (addedCount.get() > 0) {
//            log.info("{}条新知识已入库，开始重载内存缓存...", addedCount.get());
//            this.reloadKnowledgeBase();
//        } else {
//            log.info("没有新知识入库，无需重载缓存。");
//        }
//
//        String resultMessage = String.format("处理完成，新增 %d 条知识，忽略 %d 条无效或重复的知识。", addedCount.get(), skippedCount.get());
//        log.info(resultMessage);
//        return resultMessage;
//    }

    @Override
    // [修改] 这个方法现在变得非常轻量，只负责发消息
    public String processKnowledgeFile(MultipartFile file) {
        String taskId = UUID.randomUUID().toString();
        log.info("接收到知识库文件上传，生成任务ID: {}", taskId);

        try {
            // 1. 创建消息对象
            KnowledgeFileMessage message = new KnowledgeFileMessage(
                    file.getBytes(),
                    file.getOriginalFilename(),
                    taskId
            );

            // 2. 发送消息到RabbitMQ
            //    参数：交换机名, 路由键, 消息对象
            rabbitTemplate.convertAndSend(
                    RabbitMQConfig.KNOWLEDGE_EXCHANGE,
                    RabbitMQConfig.KNOWLEDGE_ROUTING_KEY,
                    message
            );

            log.info("任务 {} 已成功发送到消息队列。", taskId);

            // 3. 立即返回任务ID
            return taskId;
        } catch (IOException e) {
            log.error("读取上传文件内容失败！", e);
            throw new ServiceException("文件读取失败", 500);
        }
    }

    /**
     * 内部核心方法：从数据库加载所有知识到内存缓存中。
     */
    private void loadKnowledgeFromDb() {
        log.info("开始从数据库加载知识库到内存...");
        List<KnowledgeBase> dbList = knowledgeMapper.selectList(null);

        if (CollectionUtils.isEmpty(dbList)) {
            this.knowledgeCache = Collections.emptyList();
            log.warn("数据库中没有知识库数据，内存缓存为空。");
            return;
        }

        // 将数据库实体PO列表 转换为 内存检索用的VO列表 (KnowledgeEntry)
        this.knowledgeCache = dbList.stream().map(dbEntry -> {
            KnowledgeEntry cacheEntry = new KnowledgeEntry();
            cacheEntry.setQuestion(dbEntry.getQuestion());
            cacheEntry.setAnswer(dbEntry.getAnswer());
            cacheEntry.setKeywords(dbEntry.getKeywords());
            return cacheEntry;
        }).collect(Collectors.toList());

        log.info("知识库加载成功，共加载 {} 条记录到内存缓存。", this.knowledgeCache.size());
    }


    /**
     * 实现分页查询逻辑
     */
    @Override
    public PageVO<KnowledgeBase> listKnowledgeByPage(Integer pageNum, Integer pageSize, String keyword) {
        // 1. 创建MyBatis-Plus的分页对象
        Page<KnowledgeBase> page = new Page<>(pageNum, pageSize);

        // 2. 调用Mapper的方法，传入分页对象和查询参数
        // MyBatis-Plus的分页插件会自动拦截这个查询，并追加LIMIT语句
        IPage<KnowledgeBase> resultPage = knowledgeMapper.selectKnowledgePage(page, keyword);

        // 3. 将MyBatis-Plus的IPage对象转换为我们自定义的PageVO对象
        return new PageVO<>(resultPage.getTotal(), resultPage.getRecords());
    }

    /**
     * 实现创建知识条目的逻辑
     */
    @Override
    @Transactional // 保证操作的原子性
    public KnowledgeBase createKnowledge(KnowledgeCreateDTO createDTO) {
        // 1. 计算哈希值用于去重
        String contentToHash = createDTO.getQuestion() + createDTO.getAnswer();
        String hash = HashUtils.sha256(contentToHash);

        // 2. 检查数据库中是否已存在内容完全相同的知识
        if (knowledgeMapper.countByDocumentHash(hash) > 0) {
            // 如果存在，抛出一个业务异常，并附带409状态码
            throw new ServiceException("内容完全相同的知识已存在，请勿重复添加。", 409);
        }

        // 3. 将DTO转换为数据库实体PO
        KnowledgeBase newKnowledge = new KnowledgeBase();
        newKnowledge.setQuestion(createDTO.getQuestion());
        newKnowledge.setAnswer(createDTO.getAnswer());
        newKnowledge.setKeywords(createDTO.getKeywords());
        newKnowledge.setDocumentHash(hash);
        // createTime 和 updateTime 数据库已设置默认值
        newKnowledge.setCreateTime(LocalDateTime.now());
        newKnowledge.setUpdateTime(LocalDateTime.now());

        // 4. 插入到数据库
        knowledgeMapper.insert(newKnowledge);
        log.info("新增知识条目成功，ID: {}", newKnowledge.getId());

        // 5. 触发内存缓存的热加载，让新知识立即生效
        this.reloadKnowledgeBase();

        // 6. 返回包含了数据库生成ID的完整实体对象
        return newKnowledge;
    }

    /**
     * 实现更新知识条目的逻辑
     */
    @Override
    @Transactional
    public KnowledgeBase updateKnowledge(Long id, KnowledgeUpdateDTO updateDTO) {
        // 1. 检查要更新的知识是否存在
        KnowledgeBase existingKnowledge = knowledgeMapper.selectById(id);
        if (existingKnowledge == null) {
            throw new ServiceException("指定的知识条目不存在", 404);
        }

        // 2. 准备更新内容，并计算新的哈希值
        String newContentToHash = updateDTO.getQuestion() + updateDTO.getAnswer();
        String newHash = HashUtils.sha256(newContentToHash);

        // 3. 检查新内容是否与数据库中【其他】知识条目冲突
        //    我们需要构造一个查询，查找哈希值匹配但ID不等于当前ID的记录
        LambdaQueryWrapper<KnowledgeBase> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(KnowledgeBase::getDocumentHash, newHash)
                .ne(KnowledgeBase::getId, id);

        if (knowledgeMapper.selectCount(wrapper) > 0) {
            throw new ServiceException("更新后的内容与另一条已存在的知识重复", 409);
        }

        // 4. 更新实体对象的属性
        existingKnowledge.setQuestion(updateDTO.getQuestion());
        existingKnowledge.setAnswer(updateDTO.getAnswer());
        existingKnowledge.setKeywords(updateDTO.getKeywords());
        existingKnowledge.setDocumentHash(newHash);
        // updateTime 数据库会自动更新，也可手动设置
        existingKnowledge.setUpdateTime(LocalDateTime.now());

        // 5. 执行更新操作
        knowledgeMapper.updateById(existingKnowledge);
        log.info("更新知识条目成功，ID: {}", id);

        // 6. 触发内存缓存的热加载
        this.reloadKnowledgeBase();

        // 7. 返回更新后的完整实体
        return existingKnowledge;
    }

    /**
     * 实现删除知识条目的逻辑
     */
    @Override
    @Transactional
    public void deleteKnowledge(Long id) {
        // 1. 在删除前，先检查该条目是否存在
        int count = knowledgeMapper.deleteById(id);

        // 2. 如果deleteById返回的受影响行数为0，说明该ID不存在
        if (count == 0) {
            throw new ServiceException("指定的知识条目不存在，无法删除", 404);
        }

        log.info("删除知识条目成功，ID: {}", id);

        // 3. 删除数据后，必须触发内存缓存的热加载，以同步状态
        this.reloadKnowledgeBase();
    }
}