package com.example.Back_end.mapper;

import com.example.Back_end.dto.response.UserResponse;
import com.example.Back_end.entity.User;
import org.springframework.stereotype.Component;

@Component
public class UserMapper {
    public UserResponse toResponse(User user) {
        String imageUrl = user.getProfilePhoto() == null ? null : "/uploads/" + user.getProfilePhoto();
        return new UserResponse(user.getId(), user.getName(), user.getEmail(), user.getPhone(), imageUrl,
                user.getCreatedAt());
    }
}
