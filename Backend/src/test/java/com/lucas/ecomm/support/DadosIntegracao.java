package com.lucas.ecomm.support;

import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;

public class DadosIntegracao {
    private final Map<String,String> cpfs=new HashMap<>();
    public String cpf(String chave) { return cpfs.computeIfAbsent(chave,k->novoCpf()); }
    public static String novoCpf() {
        var random=new java.security.SecureRandom(); var numeros=new ArrayList<Integer>();
        for(int i=0;i<9;i++) numeros.add(random.nextInt(10));
        for(int tamanho=9;tamanho<11;tamanho++) {
            int soma=0; for(int i=0;i<tamanho;i++) soma+=numeros.get(i)*(tamanho+1-i);
            int digito=soma*10%11; numeros.add(digito==10?0:digito);
        }
        return String.join("",numeros.stream().map(String::valueOf).toList());
    }
    public String cpfFormatado(String chave) {
        var n=cpf(chave); return n.substring(0,3)+"."+n.substring(3,6)+"."+n.substring(6,9)+"-"+n.substring(9);
    }
    public static Map<String,Object> produto(Map<String,?> original,JdbcTemplate jdbc,boolean novo) {
        var dados=new LinkedHashMap<String,Object>(original);
        dados.putIfAbsent("alturaCm",5); dados.putIfAbsent("larguraCm",13); dados.putIfAbsent("profundidadeCm",30);
        dados.putIfAbsent("pesoKg",1.2); dados.putIfAbsent("codigoBarras","TEST-"+UUID.randomUUID());
        if(novo&&((Number)dados.getOrDefault("quantidade",0)).intValue()>0&&!dados.containsKey("estoqueInicial")) {
            var fornecedor=UUID.randomUUID();
            jdbc.update("insert into fornecedores(id,nome) values(?,?)",fornecedor,"Fornecedor integração "+fornecedor);
            dados.put("estoqueInicial",Map.of("fornecedorId",fornecedor,"dataEntrada",LocalDate.now()));
        }
        return dados;
    }
}
