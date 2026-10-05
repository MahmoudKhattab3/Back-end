package com.example.Back_end.repository;

import com.example.Back_end.entity.Block;
import com.example.Back_end.entity.BlockId;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BlockRepository extends JpaRepository<Block, BlockId> {
    List<Block> findByBlockerId(UUID blockerId);
    List<Block> findByBlockedId(UUID blockedId);
}
