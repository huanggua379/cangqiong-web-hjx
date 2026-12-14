package com.sky.mapper;

import com.github.pagehelper.Page;
import com.sky.dto.OrdersPageQueryDTO;
import com.sky.entity.Orders;
import com.sky.vo.OrderStatisticsVO;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface OrderMapper {
    void insert(Orders orders);

    Page<Orders> pageQuery(OrdersPageQueryDTO query);

    @Select("select * from orders where id = #{id} and user_id = #{userId}")
    Orders getByIdAndUserId(@Param("id") Long id, @Param("userId") Long userId);

    int cancel(@Param("id") Long id);

    Page<Orders> conditionSearch(OrdersPageQueryDTO query);

    OrderStatisticsVO overView();

    @Select("select * from orders where id = #{id}")
    Orders getById(@Param("id") Long id);

    int confirm(@Param("id") Long id);

    int rejection(@Param("id") Long id, @Param("reason") String reason);

    int markRefunded(@Param("id") Long id);

    int adminCancel(@Param("id") Long id, @Param("reason") String reason);

    int delivery(@Param("id") Long id);

    int complete(@Param("id") Long id);

@Select("select * from orders where status =#{status} and order_time < #{orderTime}")
    List<Orders> getByStatusAndOrderTimeLT(Integer status, LocalDateTime orderTime);

    // 仅更新超时且仍未支付的订单
    int update(Orders orders);
}
