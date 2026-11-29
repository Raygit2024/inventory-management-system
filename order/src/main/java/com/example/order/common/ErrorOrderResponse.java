package com.example.order.common;

import lombok.AllArgsConstructor;
import lombok.Data;

@Data
@AllArgsConstructor
public class ErrorOrderResponse implements OrderResponse{
    private String errorMessage;
}
