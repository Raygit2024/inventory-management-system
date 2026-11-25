package com.example.order.service;

import com.example.inventory.dto.InventoryDTO;
import com.example.order.dto.OrderDTO;
import com.example.order.model.Order;
import com.example.order.repository.OrderRepository;
import jakarta.transaction.Transactional;
import org.modelmapper.ModelMapper;
import org.modelmapper.TypeToken;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;

import java.util.List;
import java.util.Optional;

@Service
@Transactional
public class OrderService {
    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private ModelMapper modelMapper;
    @Autowired
    private WebClient webClient;

    public List<OrderDTO> getAllOrder() {
        List<Order> allOrders = orderRepository.findAll();
        return modelMapper.map(allOrders,  new TypeToken<List<OrderDTO>>() {}.getType());
    }

    public OrderDTO saveOrder(OrderDTO orderDTO){

        Order savedInventory = null;
        int itemId = orderDTO.getItemId();

        try{
            InventoryDTO inventoryResponse = webClient.get().uri(uriBuilder -> uriBuilder.path("http://localhost:9001/api/v1/getItemById/{itemId}").build(itemId)).retrieve().bodyToMono(InventoryDTO.class).block();

            if(inventoryResponse.getQuantity() > 0){
                Order order = modelMapper.map(orderDTO, Order.class);
                savedInventory = orderRepository.save(order);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return modelMapper.map(savedInventory,  OrderDTO.class);
    }

    public OrderDTO updateOrder(int id, OrderDTO orderDTO){
        Optional<Order> order = orderRepository.findById(id);
        Order savedOrder = null;
        if(order.isPresent()){
            Order existingOrder = order.get();
            modelMapper.map(orderDTO, existingOrder);
            savedOrder = orderRepository.save(existingOrder);
        }
        return  modelMapper.map(savedOrder, OrderDTO.class);
    }

    public String deleteOrder(int id){
        orderRepository.deleteById(id);
        return "User id " + id + " deleted successfully";
    }
}

