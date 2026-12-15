package com.sky.mapper;

import com.sky.entity.OrderDetail;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OrderDetailMapper {

    List<OrderDetail> listByOrderIds(@Param("orderIds") List<Long> orderIds);

    void insert(@Param("orderDetailList") List<OrderDetail> orderDetailList);
}
