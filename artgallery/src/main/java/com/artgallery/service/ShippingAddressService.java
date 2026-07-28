package com.artgallery.service;

import com.artgallery.model.ShippingAddress;
import com.artgallery.repository.ShippingAddressRepository;
import org.springframework.stereotype.Service;

@Service
public class ShippingAddressService {

    private final ShippingAddressRepository shippingAddressRepository;

    public ShippingAddressService(ShippingAddressRepository shippingAddressRepository) {
        this.shippingAddressRepository = shippingAddressRepository;
    }

    public ShippingAddress getByUserId(Long userId) {
        return shippingAddressRepository.findByUserId(userId);
    }

    public ShippingAddress save(ShippingAddress shippingAddress) {
        return shippingAddressRepository.save(shippingAddress);
    }

    // FIX 7.4: was living inline in UserAccountController.saveShippingAddress().
    // Business logic (does this user already have an address? copy fields
    // over vs. insert fresh) belongs here, not in the controller — every
    // other controller in this app keeps this separation correctly, this
    // was the one outlier.
    public ShippingAddress upsert(Long userId, ShippingAddress incoming) {
        ShippingAddress existing = getByUserId(userId);

        if (existing != null) {
            existing.setFullName(incoming.getFullName());
            existing.setPhone(incoming.getPhone());
            existing.setAddressLine1(incoming.getAddressLine1());
            existing.setAddressLine2(incoming.getAddressLine2());
            existing.setCity(incoming.getCity());
            existing.setState(incoming.getState());
            existing.setPostalCode(incoming.getPostalCode());
            existing.setCountry(incoming.getCountry());
            return save(existing);
        }

        incoming.setUserId(userId);
        return save(incoming);
    }
}