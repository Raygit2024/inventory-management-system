package com.example.product.controller;

import com.example.product.dto.ProductDTO;
import com.example.product.service.ProductService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// Product API management.
@RestController
@CrossOrigin
@RequestMapping(value = "api/v1")
public class ProductController {
    @Value("${server.port}")
    private String serverPort;

    @Autowired
    public ProductService productService;

    @GetMapping("/getProductByProductId/{productId}")
    public ProductDTO getProduct(@PathVariable int productId){
        System.out.println("Request handled by port: " + serverPort);
        return productService.getProductById(productId);
    }

    @GetMapping("/getProducts")
    public List<ProductDTO> getProducts(){
        return productService.getAllProducts();
    }

    @PostMapping("/createProduct")
    public ProductDTO createUser(@RequestBody ProductDTO productDTO){
        return productService.saveProduct(productDTO);
    }

    @PutMapping("/updateProduct/{id}")
    public ProductDTO putMapping(@PathVariable int id,@RequestBody ProductDTO productDTO){
        return productService.updateProduct(id, productDTO);
    }

    @DeleteMapping("/deleteProduct/{id}")
    public String deleteProduct(@PathVariable int id){
        return productService.deleteProduct(id);
    }
}


