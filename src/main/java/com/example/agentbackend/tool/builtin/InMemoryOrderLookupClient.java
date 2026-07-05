package com.example.agentbackend.tool.builtin;

import org.springframework.stereotype.Component;

import java.util.Map;

@Component
public class InMemoryOrderLookupClient implements OrderLookupClient {

    private static final Map<String, SearchOrderTool.Output> ORDERS = Map.of(
            "10086", new SearchOrderTool.Output("10086", "IN_TRANSIT", "Delayed by weather at Shanghai sorting center", false),
            "10010", new SearchOrderTool.Output("10010", "DELIVERED", "Delivered to recipient", false),
            "10000", new SearchOrderTool.Output("10000", "EXCEPTION", "Address verification failed", true)
    );

    @Override
    public SearchOrderTool.Output findByOrderId(String orderId) {
        return ORDERS.getOrDefault(
                orderId,
                new SearchOrderTool.Output(orderId, "NOT_FOUND", "No matching order found", false)
        );
    }
}
