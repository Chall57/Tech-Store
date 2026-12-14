package com.lucas.ecomm.chat.repository;
import com.lucas.ecomm.chat.model.PreferenciaChatModel;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface PreferenciaChatRepository extends JpaRepository<PreferenciaChatModel,UUID> {
    Optional<PreferenciaChatModel> findByClienteId(UUID cliente);
}
