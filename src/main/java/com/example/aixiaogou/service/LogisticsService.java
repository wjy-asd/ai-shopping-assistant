package com.example.aixiaogou.service;

import java.util.List;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.example.aixiaogou.entity.LogisticsEntity;
import com.example.aixiaogou.mapper.LogisticsMapper;
import com.example.aixiaogou.common.CurrentUserContext;
import com.example.aixiaogou.common.DomainException;

import org.springframework.stereotype.Service;

/**
 * 物流服务。
 */
@Service
public class LogisticsService {

    private final LogisticsMapper logisticsMapper;

    public LogisticsService(LogisticsMapper logisticsMapper) {
        this.logisticsMapper = logisticsMapper;
    }

    /** 按订单号查询物流 */
    /** 按订单号查询物流，并在 Service 层校验物流归属。 */
    public LogisticsEntity getByOrderNo(Long userId, String orderNo) {
        LogisticsEntity logistics = logisticsMapper.selectOne(
                new LambdaQueryWrapper<LogisticsEntity>()
                        .eq(LogisticsEntity::getOrderNo, orderNo));
        if (logistics == null) {
            throw new DomainException(404, "未找到订单号 " + orderNo + " 的物流信息");
        }
        if (!userId.equals(logistics.getUserId())) {
            throw new DomainException(403, "无权访问其他用户的物流信息");
        }
        return logistics;
    }

    /** 查询用户全部物流记录 */
    public List<LogisticsEntity> listByUser(Long userId) {
        return logisticsMapper.selectList(
                new LambdaQueryWrapper<LogisticsEntity>()
                        .eq(LogisticsEntity::getUserId, userId));
    }
}
