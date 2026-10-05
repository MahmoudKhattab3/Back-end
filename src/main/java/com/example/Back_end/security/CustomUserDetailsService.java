package com.example.Back_end.security;
import com.example.Back_end.entity.User;
import com.example.Back_end.repository.UserRepository;
import com.example.Back_end.util.IdentifierNormalizer;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
@Service
public class CustomUserDetailsService implements UserDetailsService {
    private final UserRepository users;
    public CustomUserDetailsService(UserRepository users) { this.users = users; }
    @Override public UserDetails loadUserByUsername(String identifier) {
        User user = (IdentifierNormalizer.isEmail(identifier) ? users.findByEmail(IdentifierNormalizer.email(identifier)) : users.findByPhone(IdentifierNormalizer.phone(identifier)))
                .orElseThrow(() -> new UsernameNotFoundException("User not found"));
        return org.springframework.security.core.userdetails.User.withUsername(user.getEmail()).password(user.getPasswordHash()).authorities("USER").build();
    }
}
