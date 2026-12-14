package com.lucas.ecomm.chat.repository;
import com.lucas.ecomm.chat.model.ConversaModel;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.domain.Pageable;
import java.util.*;
public interface ConversaRepository extends JpaRepository<ConversaModel,UUID> {
    List<ConversaModel> findByClienteIdOrderByCriadoEmDesc(UUID cliente,Pageable page);
    Optional<ConversaModel> findByIdAndClienteId(UUID id,UUID cliente);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select c from ConversaModel c where c.id=:id and c.cliente.id=:cliente")
    Optional<ConversaModel> bloquear(UUID id,UUID cliente);
}
