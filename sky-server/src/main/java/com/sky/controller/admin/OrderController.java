package com.sky.controller.admin;

import com.sky.dto.OrdersCancelDTO;
import com.sky.dto.OrdersConfirmDTO;
import com.sky.dto.OrdersPageQueryDTO;
import com.sky.dto.OrdersRejectionDTO;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.service.OrderService;
import com.sky.vo.OrderStatisticsVO;
import com.sky.vo.OrderVO;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Slf4j
@RestController("adminOrderController")
@RequestMapping("/admin/order")
public class OrderController {

    @Autowired
    private OrderService orderService;

    @GetMapping("/conditionSearch")
    public Result<PageResult> conditionSearch(OrdersPageQueryDTO query) {
        log.info("搜索订单，页码：{}，每页条数：{}，订单状态：{}", query.getPage(), query.getPageSize(), query.getStatus());
        if (query.getPage() < 1 || query.getPageSize() < 1) {
            return Result.error("页码和每页记录数必须大于 0");
        }
        if (query.getBeginTime() != null && query.getEndTime() != null
                && query.getBeginTime().isAfter(query.getEndTime())) {
            return Result.error("开始时间不能晚于结束时间");
        }
        return Result.success(orderService.conditionSearch(query));
    }
    @GetMapping("/statistics")
    public Result<OrderStatisticsVO> overView() {
        log.info("查询订单概览");
        return Result.success(orderService.overView());
    }

    @GetMapping("/details/{id}")
    public Result<OrderVO> details(@PathVariable("id") Long id) {
        log.info("查询订单详情，订单ID：{}", id);
        return Result.success(orderService.adminOrderDetail(id));
    }

    @PutMapping("/confirm")
    public Result<Void> confirm(@RequestBody OrdersConfirmDTO dto) {
        log.info("接收订单，订单ID：{}", dto.getId());
        orderService.confirm(dto);
        return Result.success();
    }

    @PutMapping("/rejection")
    public Result<Void> rejection(@RequestBody OrdersRejectionDTO dto) {
        log.info("拒单，订单ID：{}", dto.getId());
        orderService.rejection(dto);
        return Result.success();
    }

    @PutMapping("/cancel")
    public Result<Void> adminCancel(@RequestBody OrdersCancelDTO dto) {
        log.info("取消订单，订单ID：{}", dto.getId());
        orderService.adminCancel(dto);
        return Result.success();
    }

    @PutMapping("/delivery/{id}")
    public Result<Void> delivery(@PathVariable("id") Long id) {
        log.info("派送订单，订单ID：{}", id);
        orderService.delivery(id);
        return Result.success();
    }

    @PutMapping("/complete/{id}")
    public Result<Void> complete(@PathVariable("id") Long id) {
        log.info("完成订单，订单ID：{}", id);
        orderService.complete(id);
        return Result.success();
    }
}
