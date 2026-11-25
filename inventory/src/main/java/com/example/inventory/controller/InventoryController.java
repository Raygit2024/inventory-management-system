package com.example.inventory.controller;

import com.example.inventory.dto.InventoryDTO;
import com.example.inventory.model.Inventory;
import com.example.inventory.service.InventoryService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;

import java.util.List;

// Inventory API management.
@RestController
@CrossOrigin
@RequestMapping(value = "api/v1")
public class InventoryController {
    @Autowired
    public InventoryService inventoryService;

    @GetMapping("/getItemById/{itemId}")
    public InventoryDTO getItemById(@PathVariable int itemId) {
        return inventoryService.getInventory(itemId);
    }

    @GetMapping("/getAllInventory")
    public List<InventoryDTO> getAllInventory(){
        return inventoryService.getAllInventory();
    }

    @PostMapping("/createInventory")
    public InventoryDTO createUser(@RequestBody InventoryDTO inventoryDTO){
        return inventoryService.saveInventory(inventoryDTO);
    }

    @PutMapping("/updateInventory/{id}")
    public InventoryDTO putMapping(@PathVariable int id,@RequestBody InventoryDTO inventoryDTO){
        return inventoryService.updateInventory(id, inventoryDTO);
    }

    @DeleteMapping("/deleteInventory/{id}")
    public String deleteInventory(@PathVariable int id){
        return inventoryService.deleteInventory(id);
    }
}




