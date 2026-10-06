package com.example.Back_end.mapper;
import com.example.Back_end.dto.response.*;
import com.example.Back_end.entity.Contact;
import com.example.Back_end.entity.User;
import org.springframework.stereotype.Component;
@Component public class ContactMapper {
 public UserSummaryResponse toUserSummary(User u, boolean exists) { return new UserSummaryResponse(u.getId(),u.getName(),u.getProfilePhoto(),exists); }
 public ContactResponse toResponse(Contact c) { return new ContactResponse(c.getId(),toUserSummary(c.getContactUser(),true),c.getNickname(),c.getCreatedAt()); }
}
