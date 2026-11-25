package com.example.product.service;

import com.example.product.dto.ProductDTO;
import com.example.product.model.Product;
import com.example.product.repository.ProductRepository;
import jakarta.transaction.Transactional;
import org.modelmapper.ModelMapper;
import org.modelmapper.TypeToken;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
@Transactional
public class ProductService {
    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private ModelMapper modelMapper;

    public ProductDTO getProductById(int productId) {
        Product product = productRepository.findByProductId(productId);
        return modelMapper.map(product, ProductDTO.class);
    }

    public List<ProductDTO> getAllProducts() {
        List<Product> allUsers = productRepository.findAll();
        return modelMapper.map(allUsers,  new TypeToken<List<ProductDTO>>() {}.getType());
    }

    public ProductDTO saveProduct(ProductDTO productDTO){
        Product product = modelMapper.map(productDTO, Product.class);
        Product savedUser = productRepository.save(product);
        return modelMapper.map(savedUser,  ProductDTO.class);
    }

    public ProductDTO updateProduct(int id, ProductDTO productDTO){
        Optional<Product> product = productRepository.findById(id);
        Product savedProduct = null;
        if(product.isPresent()){
            Product existingProduct = product.get();
            modelMapper.map(productDTO, existingProduct);
            savedProduct = productRepository.save(existingProduct);
        }
        return modelMapper.map(savedProduct, ProductDTO.class);
    }

    public String deleteProduct(int id){
        productRepository.deleteById(id);
        return "User id " + id + " deleted successfully";
    }
}

