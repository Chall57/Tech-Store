package com.lucas.ecomm.chat.repository;
import com.lucas.ecomm.chat.model.FeedbackModel;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.*;
public interface FeedbackRepository extends JpaRepository<FeedbackModel,UUID> {
    Optional<FeedbackModel> findByMensagemId(UUID id);
    List<FeedbackModel> findByMensagemConversaId(UUID conversa);
}
