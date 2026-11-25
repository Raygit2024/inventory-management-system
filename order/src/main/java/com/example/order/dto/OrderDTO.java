package com.example.order.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.Date;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class OrderDTO {
    private int id;
    private int itemId;
    @JsonFormat(pattern = "dd/MM/yyyy")
    private Date orderDate;
    private int amount;
}

