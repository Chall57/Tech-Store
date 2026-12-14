package com.lucas.ecomm.chat.service;

import java.util.*;

public final class ConhecimentoHardware {
    private ConhecimentoHardware() {}
    public record Conteudo(String id,String titulo,String texto) {}
    public static final List<Conteudo> CONTEUDOS=List.of(
        new Conteudo("RAM_SSD","Memória RAM e SSD","A RAM mantém os dados em uso pelos programas. O SSD armazena arquivos e programas de forma persistente. São componentes diferentes e um não substitui o outro."),
        new Conteudo("DDR","DDR4 e DDR5","DDR4 e DDR5 são padrões diferentes de memória. A compra deve seguir o padrão suportado pela placa-mãe; não presuma que sejam intercambiáveis."),
        new Conteudo("CPU_GPU","Processador e placa de vídeo","O processador executa tarefas gerais do sistema. A placa de vídeo é especializada em processamento gráfico e também pode acelerar programas compatíveis. A escolha depende dos programas e do uso pretendido."),
        new Conteudo("COMPATIBILIDADE","Compatibilidade","Para verificar compatibilidade, informe os modelos exatos de processador, placa-mãe, memória, fonte e gabinete. É preciso conferir socket, memória suportada, conectores, potência e espaço físico nas especificações. Sem esses dados não confirmo compatibilidade."),
        new Conteudo("SSD","Escolha de armazenamento","Para escolher um SSD, compare capacidade e interface com o que a placa-mãe aceita. SATA e NVMe usam interfaces diferentes; um conector M.2, sozinho, não confirma suporte a todos os SSDs."),
        new Conteudo("VRAM","Memória da placa de vídeo","A VRAM pertence à placa de vídeo e é diferente da RAM do computador. A quantidade de memória, isoladamente, não determina o desempenho de uma placa."),
        new Conteudo("FONTE","Fonte e gabinete","Antes de escolher uma placa de vídeo, confira os conectores e a recomendação de fonte do fabricante, além das dimensões aceitas pelo gabinete. Não confirmo potência suficiente sem os modelos completos."),
        new Conteudo("JOGOS","Computador para jogos","Defina os jogos, a resolução do monitor e o orçamento. Essas informações ajudam a equilibrar processador, placa de vídeo e memória, sem prometer uma taxa de quadros que não foi medida."),
        new Conteudo("PRODUTIVIDADE","Produtividade e criação","Informe quais programas utiliza e o tipo de trabalho. Projetos grandes podem demandar mais RAM e armazenamento; aceleração por GPU depende do suporte do programa."),
        new Conteudo("ORCAMENTO","Orçamento","Informe seu orçamento por componente e o uso pretendido. Os preços exibidos nas recomendações são os cadastrados na Tech Store no momento da consulta, sujeitos a atualização."),
        new Conteudo("ATUALIZACAO","Planejar um upgrade","Informe os componentes atuais e a dificuldade que deseja resolver. Antes de comprar, confira compatibilidade e se o componente proposto atende ao objetivo da atualização.")
    );
    public static Optional<Conteudo> obter(String id) { return CONTEUDOS.stream().filter(c->c.id().equals(id)).findFirst(); }
    public static List<Conteudo> buscar(String pergunta) {
        String t=ChatService.normalizar(pergunta);
        var ids=new LinkedHashSet<String>();
        boolean ram=t.matches("(?s).*(\\bram\\b|memoria).*");
        boolean vram=t.matches("(?s).*(vram|gddr|gb da placa|memoria.{0,15}(placa|gpu)).*");
        if(ram && (t.contains("ssd")||t.contains("armazenamento")||!vram&&!t.contains("ddr"))) ids.add("RAM_SSD");
        if(t.contains("ddr")) ids.add("DDR");
        if(t.matches("(?s).*(compati[bv]|funciona.{0,10}(pc|placa)|montagem).*") ) ids.add("COMPATIBILIDADE");
        if(t.matches("(?s).*(\\bssd\\b|armazenamento|nvme|sata|m\\.2).*") && !ids.contains("RAM_SSD")) ids.add("SSD");
        if(vram) ids.add("VRAM");
        if(!vram && (t.contains("cpu")&&t.contains("gpu") || t.matches("(?s).*(o que|para que|funcao|diferenca|como funciona).*")&&t.matches("(?s).*(\\bcpu\\b|\\bgpu\\b|processador|placa de video).*"))) ids.add("CPU_GPU");
        if(t.matches("(?s).*(fonte|gabinete|conector|potencia).*") ) ids.add("FONTE");
        if(t.matches("(?s).*(fps|quadros|resolucao|pc gamer|computador para jogos).*") ) ids.add("JOGOS");
        if(t.matches("(?s).*(produtividade|edicao|criacao|trabalhar).*") ) ids.add("PRODUTIVIDADE");
        if(t.contains("defin") && t.contains("orcamento") || t.contains("precos sao")) ids.add("ORCAMENTO");
        if(t.matches("(?s).*(upgrade|atualizar|atualizacao|trocar primeiro).*") ) ids.add("ATUALIZACAO");
        return ids.stream().limit(3).map(id->obter(id).orElseThrow()).toList();
    }
}
