package studio.jiangnan.system.service.impl;

import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import studio.jiangnan.common.core.PageVO;
import studio.jiangnan.system.mapper.ChatHistoryMapper;
import studio.jiangnan.system.service.IHistoryService;
import studio.jiangnan.system.vo.history.HistorySessionVO;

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
}