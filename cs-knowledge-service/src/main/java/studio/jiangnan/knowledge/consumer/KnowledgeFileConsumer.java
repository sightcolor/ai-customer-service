package studio.jiangnan.knowledge.consumer;

import com.fasterxml.jackson.core.type.TypeReference; // [修正] 确保导入的是这个
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.amqp.rabbit.annotation.RabbitListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import studio.jiangnan.common.domain.KnowledgeEntry;
import studio.jiangnan.common.utils.HashUtils;
import studio.jiangnan.knowledge.config.RabbitMQConfig;
import studio.jiangnan.knowledge.domain.KnowledgeBase;
import studio.jiangnan.knowledge.dto.KnowledgeFileMessage;
import studio.jiangnan.knowledge.mapper.KnowledgeMapper;
import studio.jiangnan.knowledge.service.IKnowledgeService;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

@Component
@Slf4j
@RequiredArgsConstructor
public class KnowledgeFileConsumer {

    private final ObjectMapper objectMapper;
    private final KnowledgeMapper knowledgeMapper;
    private final IKnowledgeService knowledgeService;

    @RabbitListener(queues = RabbitMQConfig.KNOWLEDGE_QUEUE)
    @Transactional
    public void handleKnowledgeFileMessage(KnowledgeFileMessage message) {
        log.info("消费者收到任务 [{}]: 开始处理文件 {}", message.getTaskId(), message.getOriginalFilename());

        AtomicInteger addedCount = new AtomicInteger(0);
        AtomicInteger skippedCount = new AtomicInteger(0);

        try {
            // [修正] 现在这里的 TypeReference 和 KnowledgeEntry 都能被正确识别了
            List<KnowledgeEntry> entries = objectMapper.readValue(message.getFileContent(), new TypeReference<List<KnowledgeEntry>>() {});

            for (KnowledgeEntry entry : entries) {
                if (!StringUtils.hasText(entry.getQuestion()) || !StringUtils.hasText(entry.getAnswer())) {
                    skippedCount.incrementAndGet();
                    continue;
                }
                String hash = HashUtils.sha256(entry.getQuestion() + entry.getAnswer());
                if (knowledgeMapper.countByDocumentHash(hash) > 0) {
                    skippedCount.incrementAndGet();
                } else {
                    KnowledgeBase dbEntry = new KnowledgeBase();
                    dbEntry.setQuestion(entry.getQuestion());
                    dbEntry.setAnswer(entry.getAnswer());
                    dbEntry.setKeywords(entry.getKeywords());
                    dbEntry.setDocumentHash(hash);
                    // ... (省略其他属性设置)
                    knowledgeMapper.insert(dbEntry);
                    addedCount.incrementAndGet();
                }
            }

            log.info("任务 [{}] 处理完成。新增 {} 条，忽略 {} 条。", message.getTaskId(), addedCount.get(), skippedCount.get());

            if (addedCount.get() > 0) {
                knowledgeService.reloadKnowledgeBase();
            }

        } catch (Exception e) {
            log.error("任务 [{}] 处理失败！", message.getTaskId(), e);
        }
    }
}