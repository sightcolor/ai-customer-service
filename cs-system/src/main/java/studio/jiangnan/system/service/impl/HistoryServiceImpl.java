package studio.jiangnan.system.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import studio.jiangnan.common.core.PageVO;
import studio.jiangnan.common.exception.ServiceException;
import studio.jiangnan.system.domain.ChatHistory;
import studio.jiangnan.system.mapper.ChatHistoryMapper;
import studio.jiangnan.system.service.IHistoryService;
import studio.jiangnan.system.vo.HistoryMessageVO;
import studio.jiangnan.system.vo.history.HistorySessionVO;

import java.util.List;
import java.util.stream.Collectors;

@Service
public class HistoryServiceImpl implements IHistoryService {

    private final ChatHistoryMapper chatHistoryMapper;

    @Autowired
    public HistoryServiceImpl(ChatHistoryMapper chatHistoryMapper) {
        this.chatHistoryMapper = chatHistoryMapper;
    }

    @Override
    public PageVO<HistorySessionVO> listSessionsByPage(Long userId, int pageNum, int pageSize) {
        // 1. 创建MyBatis-Plus的分页对象
        IPage<HistorySessionVO> page = new Page<>(pageNum, pageSize);

        // 2. 调用我们自定义的Mapper方法进行查询
        // MyBatis-Plus分页插件会拦截这个方法，并自动添加分页逻辑
        IPage<HistorySessionVO> resultPage = chatHistoryMapper.selectSessionsByPage(page, userId);

        // 3. 将MyBatis-Plus的IPage对象转换为我们自定义的PageVO对象
        return new PageVO<>(resultPage.getTotal(), resultPage.getRecords());
    }

    @Override
    public List<HistoryMessageVO> listMessagesBySessionId(Long userId, String sessionId) {
        // 1. 构建查询条件
        LambdaQueryWrapper<ChatHistory> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper
                // 安全性：确保只能查询到自己的聊天记录
                .eq(ChatHistory::getUserId, userId)
                // 业务条件：查询指定会话ID的记录
                .eq(ChatHistory::getSessionId, sessionId)
                // 排除占位符或未完成的记录
                .ne(ChatHistory::getResponse, "PENDING")
                .ne(ChatHistory::getResponse, "CANCELED OR NO RESPONSE")
                // 按创建时间升序排列，保证问答顺序正确
                .orderByAsc(ChatHistory::getCreateTime);

        // 2. 执行查询
        List<ChatHistory> chatHistories = chatHistoryMapper.selectList(queryWrapper);

        // 3. 将PO列表转换为VO列表 (PO -> DTO/VO Conversion)
        return chatHistories.stream().map(history -> {
            HistoryMessageVO vo = new HistoryMessageVO();
            // 使用 Spring 的 BeanUtils 或手动 set 来进行属性拷贝
            BeanUtils.copyProperties(history, vo);
            return vo;
        }).collect(Collectors.toList());
    }

    @Override
    public void deleteHistoryMessage(Long userId, Long historyId) {
        // 1. 根据 historyId 查询记录
        ChatHistory chatHistory = chatHistoryMapper.selectById(historyId);

        // 2. 检查记录是否存在
        if (chatHistory == null) {
            // 抛出业务异常，由全局异常处理器转换为 404 Not Found
            throw new ServiceException("记录不存在", 404);
        }

        // 3. 权限校验：检查记录的拥有者是否是当前操作用户
        if (!chatHistory.getUserId().equals(userId)) {
            // 抛出业务异常，由全局异常处理器转换为 403 Forbidden
            throw new ServiceException("无权删除不属于自己的记录", 403);
        }

        // 4. 执行删除操作
        int deletedRows = chatHistoryMapper.deleteById(historyId);

        // 检查删除是否真的成功
        if (deletedRows == 0) {
            throw new ServiceException("记录不存在或已被删除", 404);
        }
    }
}