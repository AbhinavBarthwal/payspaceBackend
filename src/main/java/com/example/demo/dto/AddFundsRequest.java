package com.example.demo.dto;

import lombok.Data;
import java.math.BigDecimal;

@Data
public class AddFundsRequest {
    private BigDecimal amount;
    private String category;
}