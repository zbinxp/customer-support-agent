package com.example.agentbackend.tool.builtin;

public interface OrderLookupClient {
    SearchOrderTool.Output findByOrderId(String orderId);
}
