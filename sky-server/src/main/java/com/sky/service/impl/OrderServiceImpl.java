package com.sky.service.impl;

import com.alibaba.fastjson.JSON;
import com.github.pagehelper.Page;
import com.github.pagehelper.PageHelper;
import com.sky.constant.MessageConstant;
import com.sky.context.BaseContext;
import com.sky.dto.OrdersCancelDTO;
import com.sky.dto.OrdersConfirmDTO;
import com.sky.dto.OrdersPageQueryDTO;
import com.sky.dto.OrdersRejectionDTO;
import com.sky.dto.OrdersSubmitDTO;
import com.sky.entity.*;
import com.sky.exception.AddressBookBusinessException;
import com.sky.exception.OrderBusinessException;
import com.sky.exception.ShoppingCartBusinessException;
import com.sky.mapper.AddressBookMapper;
import com.sky.mapper.OrderDetailMapper;
import com.sky.mapper.OrderMapper;
import com.sky.mapper.ShoppingCartMapper;
import com.sky.result.PageResult;
import com.sky.service.OrderService;
import com.sky.utils.WeChatPayUtil;
import com.sky.vo.OrderStatisticsVO;
import com.sky.vo.OrderSubmitVO;
import com.sky.vo.OrderVO;
import com.sky.websocket.WebSocketServer;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.util.HashMap;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Slf4j
@Service
public class OrderServiceImpl implements OrderService {

    @Autowired
    private WebSocketServer webSocketServer;

    @Autowired
    private OrderMapper orderMapper;
    @Autowired
    private OrderDetailMapper orderDetailMapper;
    @Autowired
    private AddressBookMapper addressBookMapper;
    @Autowired
    private ShoppingCartMapper shoppingCartMapper;
    @Autowired
    private WeChatPayUtil weChatPayUtil;
    @Transactional
    public OrderSubmitVO submitOrder(OrdersSubmitDTO ordersSubmitDTO) {
AddressBook addressBook=addressBookMapper.getById(ordersSubmitDTO.getAddressBookId());
if (addressBook==null){
    throw new AddressBookBusinessException(MessageConstant.ADDRESS_BOOK_IS_NULL);
}
        Long userId = BaseContext.getCurrentId();
        ShoppingCart shoppingCart=new ShoppingCart();
        shoppingCart.setUserId(userId);
        List<ShoppingCart> shoppingCartList = shoppingCartMapper.list(shoppingCart);
        if (shoppingCartList==null || shoppingCartList.size()==0){
            throw new ShoppingCartBusinessException(MessageConstant.SHOPPING_CART_IS_NULL);
        }
        Orders orders=new Orders();
        BeanUtils.copyProperties(ordersSubmitDTO,orders);
        orders.setOrderTime(LocalDateTime.now());
        orders.setPayStatus(Orders.UN_PAID);
        orders.setStatus(Orders.PENDING_PAYMENT);
        orders.setNumber(String.valueOf(System.currentTimeMillis()));
        orders.setPhone(addressBook.getPhone());
        orders.setConsignee(addressBook.getConsignee());
        orders.setAddress(Stream.of(addressBook.getProvinceName(), addressBook.getCityName(),
                        addressBook.getDistrictName(), addressBook.getDetail())
                .filter(StringUtils::hasText)
                .collect(Collectors.joining()));
        orders.setUserId(userId);
        orderMapper.insert(orders);
        List<OrderDetail> orderDetailList=new ArrayList<>();
        for (ShoppingCart cart : shoppingCartList) {
            OrderDetail orderDetail=new OrderDetail();
            BeanUtils.copyProperties(cart,orderDetail);
            orderDetail.setOrderId(orders.getId());
            orderDetailList.add(orderDetail);
        }
        orderDetailMapper.insert(orderDetailList);
        shoppingCartMapper.clean(userId);
        OrderSubmitVO orderSubmitVO = OrderSubmitVO.builder()
                .id(orders.getId())
                .orderTime(orders.getOrderTime())
                .orderNumber(orders.getNumber())
                .orderAmount(orders.getAmount())
                .build();
        return orderSubmitVO;

    }

    public PageResult historyOrders(OrdersPageQueryDTO ordersPageQueryDTO) {
        ordersPageQueryDTO.setUserId(BaseContext.getCurrentId());

        PageHelper.startPage(ordersPageQueryDTO.getPage(), ordersPageQueryDTO.getPageSize());
        Page<Orders> orders = orderMapper.pageQuery(ordersPageQueryDTO);
        if (orders.isEmpty()) {
            return new PageResult(orders.getTotal(), Collections.emptyList());
        }

        List<Long> orderIds = orders.stream().map(Orders::getId).collect(Collectors.toList());
        Map<Long, List<OrderDetail>> detailsByOrder = orderDetailMapper.listByOrderIds(orderIds)
                .stream().collect(Collectors.groupingBy(OrderDetail::getOrderId));
        List<OrderVO> records = new ArrayList<>(orders.size());
        for (Orders order : orders) {
            OrderVO record = new OrderVO();
            BeanUtils.copyProperties(order, record);
            record.setOrderDetailList(detailsByOrder.getOrDefault(order.getId(), Collections.emptyList()));
            records.add(record);
        }
        return new PageResult(orders.getTotal(), records);
    }

    @Override
    public OrderVO orderDetail(Long id) {
        Orders order = orderMapper.getByIdAndUserId(id, BaseContext.getCurrentId());
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }

        OrderVO orderVO = new OrderVO();
        BeanUtils.copyProperties(order, orderVO);
        orderVO.setOrderDetailList(orderDetailMapper.listByOrderIds(Collections.singletonList(id)));
        return orderVO;
    }

    public void cancel(Long id) {
        Orders order = orderMapper.getByIdAndUserId(id, BaseContext.getCurrentId());
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        if (!Orders.PENDING_PAYMENT.equals(order.getStatus())
                && !Orders.TO_BE_CONFIRMED.equals(order.getStatus())) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        if (Orders.PAID.equals(order.getPayStatus())) {
            throw new OrderBusinessException("订单已支付，请先办理退款");
        }
        if (orderMapper.cancel(id) != 1) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
    }

    @Override
    @Transactional
    public void repetition(Long id) {
        OrderVO order = orderDetail(id);
        List<OrderDetail> details = order.getOrderDetailList();
        if (details.isEmpty()) {
            throw new OrderBusinessException("订单中没有可添加的商品");
        }

        LocalDateTime now = LocalDateTime.now();
        for (OrderDetail detail : details) {
            ShoppingCart item = new ShoppingCart();
            BeanUtils.copyProperties(detail, item, "id");
            item.setUserId(order.getUserId());
            item.setCreateTime(now);
            shoppingCartMapper.insert(item);
        }
    }

    @Override
    public PageResult conditionSearch(OrdersPageQueryDTO query) {
        PageHelper.startPage(query.getPage(), query.getPageSize());
        Page<Orders> orders = orderMapper.conditionSearch(query);
        if (orders.isEmpty()) {
            return new PageResult(orders.getTotal(), Collections.emptyList());
        }

        List<Long> orderIds = orders.stream().map(Orders::getId).collect(Collectors.toList());
        Map<Long, String> dishesByOrder = orderDetailMapper.listByOrderIds(orderIds).stream()
                .collect(Collectors.groupingBy(OrderDetail::getOrderId,
                        Collectors.mapping(detail -> detail.getName() + "*" + detail.getNumber() + ";",
                                Collectors.joining())));

        List<OrderVO> records = new ArrayList<>(orders.size());
        for (Orders order : orders) {
            OrderVO record = new OrderVO();
            BeanUtils.copyProperties(order, record);
            record.setOrderDishes(dishesByOrder.getOrDefault(order.getId(), ""));
            records.add(record);
        }
        return new PageResult(orders.getTotal(), records);
    }


    public OrderStatisticsVO overView() {
        return orderMapper.overView();
    }

    @Override
    public OrderVO adminOrderDetail(Long id) {
        Orders order = orderMapper.getById(id);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }

        List<OrderDetail> details = orderDetailMapper.listByOrderIds(Collections.singletonList(id));
        OrderVO orderVO = new OrderVO();
        BeanUtils.copyProperties(order, orderVO);
        orderVO.setOrderDetailList(details);
        orderVO.setOrderDishes(details.stream()
                .map(detail -> detail.getName() + "*" + detail.getNumber() + ";")
                .collect(Collectors.joining()));
        return orderVO;
    }

    @Override
    public void confirm(OrdersConfirmDTO dto) {
        Long id = dto.getId();
        validateOrderId(id);
        if (orderMapper.confirm(id) != 1) {
            throw orderDecisionError(id);
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void rejection(OrdersRejectionDTO dto) {
        Long id = dto.getId();
        validateOrderId(id);
        if (!StringUtils.hasText(dto.getRejectionReason())) {
            throw new OrderBusinessException("拒单原因不能为空");
        }

        // 先锁定待接单记录，避免并发接单或重复申请退款。
        if (orderMapper.rejection(id, dto.getRejectionReason().trim()) != 1) {
            throw orderDecisionError(id);
        }
        Orders order = orderMapper.getById(id);
        if (Orders.PAID.equals(order.getPayStatus())) {
            refundRejectedOrder(order);
        }
    }

    private void validateOrderId(Long id) {
        if (id == null || id <= 0) {
            throw new OrderBusinessException("订单ID必须为正整数");
        }
    }

    private OrderBusinessException orderDecisionError(Long id) {
        return new OrderBusinessException(orderMapper.getById(id) == null
                ? MessageConstant.ORDER_NOT_FOUND : MessageConstant.ORDER_STATUS_ERROR);
    }

    private void refundRejectedOrder(Orders order) {
        String number = order.getNumber();
        if (!StringUtils.hasText(number) || order.getAmount() == null || order.getAmount().signum() <= 0) {
            throw new OrderBusinessException("退款所需的订单号或金额无效");
        }

        String status;
        try {
            // 使用固定退款单号，重试时避免重复退款。
            String response = weChatPayUtil.refund(number, number, order.getAmount(), order.getAmount());
            status = JSON.parseObject(response).getString("status");
        } catch (Exception ex) {
            throw new OrderBusinessException("退款结果未知，请核对微信退款状态");
        }
        if ("SUCCESS".equals(status)) {
            if (orderMapper.markRefunded(order.getId()) != 1) {
                throw new OrderBusinessException("退款状态更新失败，请核对微信退款状态");
            }
        } else if (!"PROCESSING".equals(status)) {
            throw new OrderBusinessException("退款申请未成功，请核对微信退款状态");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void adminCancel(OrdersCancelDTO dto) {
        Long id = dto.getId();
        validateOrderId(id);
        if (!StringUtils.hasText(dto.getCancelReason())) {
            throw new OrderBusinessException("取消原因不能为空");
        }
        if (orderMapper.adminCancel(id, dto.getCancelReason().trim()) != 1) {
            throw orderDecisionError(id);
        }
        Orders order = orderMapper.getById(id);
        if (Orders.PAID.equals(order.getPayStatus())) {
            refundRejectedOrder(order);
        }
    }

    @Override
    public void delivery(Long id) {
        validateOrderId(id);
        if (orderMapper.delivery(id) != 1) {
            throw orderDecisionError(id);
        }
    }

    @Override
    public void complete(Long id) {
        validateOrderId(id);
        if (orderMapper.complete(id) != 1) {
            throw orderDecisionError(id);
        }
    }

    @Override
    public void notifyNewOrder(Long id) {
        validateOrderId(id);
        Orders order = orderMapper.getById(id);
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        if (Orders.PAID.equals(order.getPayStatus()) && Orders.TO_BE_CONFIRMED.equals(order.getStatus())) {
            sendOrderNotice(order, 1, "来单提醒，订单号：");
        }
    }

    @Override
    public void reminder(Long id) {
        validateOrderId(id);
        Orders order = orderMapper.getByIdAndUserId(id, BaseContext.getCurrentId());
        if (order == null) {
            throw new OrderBusinessException(MessageConstant.ORDER_NOT_FOUND);
        }
        Integer status = order.getStatus();
        if (!Orders.PAID.equals(order.getPayStatus()) ||
                !(Orders.TO_BE_CONFIRMED.equals(status) || Orders.CONFIRMED.equals(status)
                        || Orders.DELIVERY_IN_PROGRESS.equals(status))) {
            throw new OrderBusinessException(MessageConstant.ORDER_STATUS_ERROR);
        }
        sendOrderNotice(order, 2, "用户催单，订单号：");
    }

    private void sendOrderNotice(Orders order, int type, String title) {
        Map<String, Object> message = new HashMap<>();
        message.put("type", type);
        message.put("orderId", order.getId());
        message.put("content", title + order.getNumber());
        log.info("推送订单提醒，类型：{}，订单ID：{}", type, order.getId());
        webSocketServer.sendToAllClient(JSON.toJSONString(message));
    }
}
