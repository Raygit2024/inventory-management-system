package com.example.order.service;

import com.example.inventory.dto.InventoryDTO;
import com.example.inventory.model.Inventory;
import com.example.order.common.ErrorOrderResponse;
import com.example.order.common.OrderResponse;
import com.example.order.common.SuccessOrderResponse;
import com.example.order.dto.OrderDTO;
import com.example.order.model.Order;
import com.example.order.repository.OrderRepository;
import com.example.product.dto.ProductDTO;
import jakarta.transaction.Transactional;
import org.modelmapper.ModelMapper;
import org.modelmapper.TypeToken;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientRequestException;
import org.springframework.web.reactive.function.client.WebClientResponseException;

import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Service
@Transactional
public class OrderService {
    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private ModelMapper modelMapper;

    @Autowired
    private WebClient.Builder webClientBuilder;

    public List<OrderDTO> getAllOrder() {
        List<Order> allOrders = orderRepository.findAll();
        return modelMapper.map(allOrders,  new TypeToken<List<OrderDTO>>() {}.getType());
    }

    public OrderResponse saveOrder(OrderDTO orderDTO){

        int itemId = orderDTO.getItemId();
        int orderAmount  = orderDTO.getAmount();

        try{
            InventoryDTO inventoryResponse = webClientBuilder.build().get().uri("http://inventory/api/v1/getItemById/{itemId}", itemId).retrieve().bodyToMono(InventoryDTO.class).block();
            System.out.println(inventoryResponse);
            assert inventoryResponse != null;
            int productId = inventoryResponse.getProductId();
            ProductDTO productResponse = webClientBuilder.build().get().uri("http://product/api/v1/getProductByProductId/{productId}", productId).retrieve().bodyToMono(ProductDTO.class).block();
            System.out.println(productResponse);

            if((inventoryResponse.getQuantity() >= orderAmount)){
                assert productResponse != null;
                if(productResponse.isForSale()){
                    Order order = modelMapper.map(orderDTO, Order.class);
                    orderRepository.save(order);
                    return new SuccessOrderResponse(orderDTO);
                }
                else{
                    return new ErrorOrderResponse("Item is not for sale");
                }
            }
            else{
                return new ErrorOrderResponse("Item is not available in the stock. Try again later....");
            }
        }
        catch (WebClientResponseException e) {                // 404: item/product doesn't exist
            return new ErrorOrderResponse("Item or product not found");
        }
//        catch (WebClientResponseException e) {                         // any other error response (400, 500...)
//            return new ErrorOrderResponse("Inventory or product service returned an error");
//        }
        catch (WebClientRequestException e) {                          // service stopped / unreachable
            return new ErrorOrderResponse("A required service is unavailable, please try again later");
        }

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

