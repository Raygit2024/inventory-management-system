package com.example.inventory.service;

import com.example.inventory.dto.InventoryDTO;
import com.example.inventory.model.Inventory;
import com.example.inventory.repository.InventoryRepository;
import jakarta.transaction.Transactional;
import org.modelmapper.ModelMapper;
import org.modelmapper.TypeToken;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

@Service
@Transactional
public class InventoryService {
    @Autowired
    private InventoryRepository inventoryRepository;

    @Autowired
    private ModelMapper modelMapper;

    public InventoryDTO getInventory(int itemId) {
        Inventory inventory = inventoryRepository.findByItemId(itemId);
        return modelMapper.map(inventory, InventoryDTO.class);
    }

    public List<InventoryDTO> getAllInventory() {
        List<Inventory> allUsers = inventoryRepository.findAll();
        return modelMapper.map(allUsers,  new TypeToken<List<InventoryDTO>>() {}.getType());
    }

    public InventoryDTO saveInventory(InventoryDTO inventoryDTO){
        Inventory inventory = modelMapper.map(inventoryDTO, Inventory.class);
        Inventory savedInventory = inventoryRepository.save(inventory);
        return modelMapper.map(savedInventory,  InventoryDTO.class);
    }

    public InventoryDTO updateInventory(int id, InventoryDTO inventoryDTO){
        Optional<Inventory> inventory = inventoryRepository.findById(id);
        Inventory savedUser = null;
        if(inventory.isPresent()){
            Inventory existingInventory = inventory.get();
            modelMapper.map(inventoryDTO, existingInventory);
            savedUser = inventoryRepository.save(existingInventory);
        }
        return  modelMapper.map(savedUser, InventoryDTO.class);
    }

    public String deleteInventory(int id){
        inventoryRepository.deleteById(id);
        return "User id " + id + " deleted successfully";
    }
//    improve: Use itemID to delete the item not the normal id.
}

