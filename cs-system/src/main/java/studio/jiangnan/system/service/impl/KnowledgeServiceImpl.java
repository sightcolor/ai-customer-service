package studio.jiangnan.system.service.impl;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;
import studio.jiangnan.system.domain.KnowledgeEntry;
import studio.jiangnan.system.service.IKnowledgeService;

import javax.annotation.PostConstruct;
import java.io.InputStream;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

@Slf4j
@Service // 将此具体实现注册为Spring Bean
@RequiredArgsConstructor
public class KnowledgeServiceImpl implements IKnowledgeService {

    private final ObjectMapper objectMapper;
    private List<KnowledgeEntry> knowledgeBase;

    /**
     * 在服务启动后，自动执行初始化加载。
     * @PostConstruct 注解保证了此方法在依赖注入完成后被自动调用。
     */
    @PostConstruct
    public void init() {
        this.loadKnowledgeBaseFromFile();
    }

    /**
     * 实现接口中定义的热重载方法。
     * 当前实现是直接重新执行一次文件加载逻辑。
     */
    @Override
    public void reloadKnowledgeBase() {
        log.info("触发知识库热重载...");
        this.loadKnowledgeBaseFromFile();
    }

    /**
     * 实现接口中定义的检索方法。
     */
    @Override
    public Optional<String> search(String userQuestion) {
        if (CollectionUtils.isEmpty(knowledgeBase) || !StringUtils.hasText(userQuestion)) {
            return Optional.empty();
        }

        for (KnowledgeEntry entry : knowledgeBase) {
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

    /**
     * 内部私有方法，负责实际的文件读取和解析逻辑。
     */
    private void loadKnowledgeBaseFromFile() {
        log.info("开始从 'knowledge_base.json' 文件加载知识库...");
        try (InputStream inputStream = getClass().getClassLoader().getResourceAsStream("knowledge_base.json")) {
            if (inputStream == null) {
                log.error("知识库文件 'knowledge_base.json' 未在resources目录中找到！");
                this.knowledgeBase = Collections.emptyList();
                return;
            }
            this.knowledgeBase = objectMapper.readValue(inputStream, new TypeReference<List<KnowledgeEntry>>() {});
            log.info("知识库加载成功，共加载 {} 条记录。", knowledgeBase.size());
        } catch (Exception e) {
            log.error("加载知识库文件时发生严重错误！系统将使用空知识库运行。", e);
            this.knowledgeBase = Collections.emptyList();
        }
    }
}