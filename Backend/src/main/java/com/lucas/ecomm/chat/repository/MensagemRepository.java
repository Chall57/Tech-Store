package com.lucas.ecomm.chat.repository;
import com.lucas.ecomm.chat.model.MensagemModel;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.domain.Pageable;
import java.util.*;
public interface MensagemRepository extends JpaRepository<MensagemModel,UUID> {
    List<MensagemModel> findByConversaIdOrderByCriadoEmDescIdDesc(UUID conversa,Pageable page);
    Optional<MensagemModel> findByConversaIdAndChaveOperacao(UUID conversa,UUID chave);
    Optional<MensagemModel> findByRespostaAId(UUID mensagem);
}
