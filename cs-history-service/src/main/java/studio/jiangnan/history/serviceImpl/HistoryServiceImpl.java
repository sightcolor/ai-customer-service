package studio.jiangnan.history.serviceImpl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import studio.jiangnan.common.core.PageVO;
import studio.jiangnan.common.exception.ServiceException;
import studio.jiangnan.history.domain.ChatHistory;
import studio.jiangnan.history.mapper.ChatHistoryMapper;
import studio.jiangnan.history.service.IHistoryService;
import studio.jiangnan.history.vo.HistoryMessageVO;
import studio.jiangnan.history.vo.HistorySessionVO;

import java.time.LocalDateTime;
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

    @Override
    public void deleteSession(Long userId, String sessionId) {
        // 1. 权限与存在性校验：检查该用户在该会话下是否存在任何记录
        // 这里使用 QueryWrapper 来构造一个只查询 count 的高效SQL
        QueryWrapper<ChatHistory> queryWrapper = new QueryWrapper<>();
        queryWrapper.eq("user_id", userId)
                .eq("session_id", sessionId);

        Long count = chatHistoryMapper.selectCount(queryWrapper);

        // 如果count为0，说明这个会话要么不存在，要么不属于该用户。
        // 两种情况都无需继续操作。直接返回即可，因为客户端的目标（该会话消失）已经达成。
        if (count == 0) {
            // 对于 DELETE 操作，如果目标资源已经不存在，返回成功是符合幂等性原则的。
            // 因此这里我们不抛出404异常，而是直接静默成功。
            return;
        }

        // 2. 执行删除操作
        // 构建删除条件，再次确认 user_id 和 session_id，增加一层保险
        LambdaQueryWrapper<ChatHistory> deleteWrapper = new LambdaQueryWrapper<>();
        deleteWrapper.eq(ChatHistory::getUserId, userId)
                .eq(ChatHistory::getSessionId, sessionId);

        chatHistoryMapper.delete(deleteWrapper);
    }

    @Override
    public Long createHistory(ChatHistory chatHistory) {
        chatHistoryMapper.insert(chatHistory);
        // insert后，ID会自动回填到 chatHistory 对象中
        return chatHistory.getId();
    }

    @Override
    public void updateHistoryResponse(Long id, String response) {
        ChatHistory updateEntity = new ChatHistory();
        updateEntity.setId(id);
        updateEntity.setResponse(response);
        updateEntity.setUpdateTime(LocalDateTime.now());
        chatHistoryMapper.updateById(updateEntity);
    }

    @Override
    public List<ChatHistory> listRecentHistories(Long userId, String sessionId, int limit) {
        LambdaQueryWrapper<ChatHistory> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(ChatHistory::getUserId, userId)
                .eq(ChatHistory::getSessionId, sessionId)
                .ne(ChatHistory::getResponse, "PENDING") // 排除占位记录
                .orderByDesc(ChatHistory::getCreateTime)
                .last("LIMIT " + limit);
        return chatHistoryMapper.selectList(queryWrapper);
    }
}