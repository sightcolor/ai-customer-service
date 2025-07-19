package studio.jiangnan.common.core;

import java.util.List;

public class PageVO<T> {

    private long total;
    private List<T> list;

    public PageVO(long total, List<T> list) {
        this.total = total;
        this.list = list;
    }

    // Getters and Setters
    public long getTotal() {
        return total;
    }

    public void setTotal(long total) {
        this.total = total;
    }

    public List<T> getList() {
        return list;
    }

    public void setList(List<T> list) {
        this.list = list;
    }
}