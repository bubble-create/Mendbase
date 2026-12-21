package com.repairsystem.dao;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.repairsystem.entity.Orders;
import org.apache.ibatis.annotations.Param;

public interface OrdersMapper {

    class OrderInfo extends Orders {
        public String adminName;
        public String roomName;
        public String buildingName;
    }

    Page<OrderInfo> list(Page<OrderInfo> page, @Param("history") boolean history, @Param("keyword") String keyword,
                        @Param("owner") Long owner);

    OrderInfo detail(@Param("id") long id, @Param("history") boolean history, @Param("owner") Long owner);

    OrderInfo progress(@Param("id") long id, @Param("hash") byte[] hash, @Param("history") boolean history);

    Orders lock(@Param("id") long id, @Param("owner") long owner, @Param("includeOpen") boolean includeOpen);
    Orders lockHistory(@Param("id") long id, @Param("owner") long owner);

    int  pending(@Param("roomId") long roomId, @Param("number") int number);

    void insert(@Param("order") Orders order, @Param("hash") byte[] hash);

    int accept(@Param("id") long id, @Param("adminId") long adminId);

    void archive(@Param("id") long id, @Param("remark") String remark);

    void deleteActive(long id);
    void deleteHistory(long id);
    void editActive(@Param("id") long id, @Param("problem") String problem);
}
