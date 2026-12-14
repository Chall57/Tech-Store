import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Alert, CircularProgress } from '@mui/material'
import { Link } from 'react-router-dom'
import { useDemoStore } from '../context/DemoContext'
import { chatService, type ChatConversa, type ChatMensagem, type ChatPreferencias } from '../services/chatService'
import { produtoService } from '../services/produtoService'
import { errorMessage } from '../services/api'

const reais = (value: number) => value.toLocaleString('pt-BR', { style: 'currency', currency: 'BRL' })

function Preferencias({ cliente, valor, fechar }: { cliente: string; valor: ChatPreferencias; fechar: () => void }) {
  const [form, setForm] = useState(valor)
  const client = useQueryClient()
  const domains = useQuery({ queryKey: ['dominios-catalogo'], queryFn: produtoService.dominios })
  const salvar = useMutation({ mutationFn: () => chatService.salvarPreferencias(cliente, form), onSuccess: data => {
    client.setQueryData(['chat-preferencias', cliente], data); fechar()
  } })
  return <form className="ai-help__preferences" aria-label="Preferências de hardware" onSubmit={event => { event.preventDefault(); salvar.mutate() }}>
    <strong>Suas preferências</strong>
    <label>Uso principal<select name="finalidade" value={form.finalidade} onChange={event => setForm({ ...form, finalidade: event.target.value as ChatPreferencias['finalidade'] })}>
      <option value="GERAL">Uso geral</option><option value="JOGOS">Jogos</option><option value="PRODUTIVIDADE">Produtividade</option><option value="CRIACAO">Criação de conteúdo</option>
    </select></label>
    <label>Orçamento por componente (R$)<input name="orcamento" type="number" min="0.01" max="99999999" step="0.01" value={form.orcamento ?? ''} onChange={event => setForm({ ...form, orcamento: event.target.value ? Number(event.target.value) : null })} /></label>
    <fieldset><legend>Categorias de interesse</legend>{domains.data?.categorias.map(category => <label key={category.id} className="ai-help__check"><input type="checkbox" name={`interesse-${category.id}`} checked={form.categorias.includes(category.id)} onChange={event => setForm({ ...form, categorias: event.target.checked ? [...form.categorias, category.id] : form.categorias.filter(id => id !== category.id) })} />{category.nome}</label>)}</fieldset>
    <label>Componentes atuais (opcional)<textarea name="componentes" maxLength={500} value={form.componentes} onChange={event => setForm({ ...form, componentes: event.target.value })} placeholder="Modelos da placa-mãe, processador, fonte…" /></label>
    {(salvar.error || domains.error) && <Alert severity="error">{errorMessage(salvar.error ?? domains.error)}</Alert>}
    <div><button type="submit" disabled={salvar.isPending}>Salvar preferências</button><button type="button" onClick={fechar}>Voltar ao chat</button></div>
  </form>
}

function Message({ mensagem, cliente, conversa }: { mensagem: ChatMensagem; cliente: string; conversa: string }) {
  const client = useQueryClient()
  const avaliar = useMutation({ mutationFn: (util: boolean) => chatService.avaliar(cliente, mensagem.id, util), onSuccess: feedback => {
    client.setQueryData<ChatConversa>(['chat-conversa', cliente, conversa], current => current && ({ ...current, mensagens: current.mensagens.map(m => m.id === mensagem.id ? { ...m, feedback } : m) }))
  } })
  return <div className={`ai-message ai-message--${mensagem.papel === 'ASSISTENTE' ? 'assistant' : 'customer'}`} data-message-id={mensagem.id}>
    {mensagem.papel === 'ASSISTENTE' && <span aria-hidden="true">IA</span>}
    <div className="ai-message__body"><p>{mensagem.texto}</p>
      {mensagem.estado === 'ERRO' && <small role="status">Não foi possível concluir esta resposta.</small>}
      {mensagem.produtos.map(produto => <article className="ai-product" key={produto.id}>
        <Link to={`/produtos/${produto.id}`}><strong>{produto.nome}</strong></Link><span>{reais(produto.preco)}</span>
        <small>{produto.descricao}</small><Link className="ai-product__link" to={`/produtos/${produto.id}`}>Ver produto →</Link>
      </article>)}
      {mensagem.papel === 'ASSISTENTE' && mensagem.estado === 'OK' && <div className="ai-feedback" aria-label="Avaliar resposta">
        <button type="button" aria-pressed={mensagem.feedback?.util === true} disabled={avaliar.isPending} onClick={() => avaliar.mutate(true)}>👍 Útil</button>
        <button type="button" aria-pressed={mensagem.feedback?.util === false} disabled={avaliar.isPending} onClick={() => avaliar.mutate(false)}>👎 Não útil</button>
        {mensagem.feedback && <small role="status">Avaliação salva</small>}
      </div>}
      {avaliar.error && <Alert severity="error">{errorMessage(avaliar.error)}</Alert>}
    </div>
  </div>
}

function CustomerChat({ cliente }: { cliente: string }) {
  const [isOpen, setIsOpen] = useState(false)
  const [selected, setSelected] = useState<string | null>(null)
  const [draft, setDraft] = useState('')
  const [showPreferences, setShowPreferences] = useState(false)
  const lastAttempt = useRef<{ texto: string; chave: string } | null>(null)
  const messagesElement = useRef<HTMLDivElement>(null)
  const client = useQueryClient()
  const lista = useQuery({ queryKey: ['chat-conversas', cliente], queryFn: ({ signal }) => chatService.listar(cliente, signal), enabled: isOpen })
  const conversaId = selected ?? lista.data?.[0]?.id
  const conversa = useQuery({ queryKey: ['chat-conversa', cliente, conversaId], queryFn: ({ signal }) => chatService.consultar(cliente, conversaId!, signal), enabled: isOpen && !!conversaId,
    refetchInterval: query => query.state.data?.processando ? 1500 : false })
  const preferencias = useQuery({ queryKey: ['chat-preferencias', cliente], queryFn: ({ signal }) => chatService.preferencias(cliente, signal), enabled: isOpen && showPreferences })
  const status = useQuery({ queryKey: ['chat-status', cliente], queryFn: ({ signal }) => chatService.status(cliente, signal), enabled: isOpen, staleTime: 30000, retry: false })
  const nova = useMutation({ mutationFn: () => chatService.criar(cliente), onSuccess: data => {
    client.setQueryData(['chat-conversa', cliente, data.id], data); setSelected(data.id)
    void client.invalidateQueries({ queryKey: ['chat-conversas', cliente] })
  } })
  const envio = useMutation({ mutationFn: async (texto: string) => {
    let id = conversaId
    if (!id) { const criada = await chatService.criar(cliente); id = criada.id; setSelected(id) }
    if (lastAttempt.current?.texto !== texto) lastAttempt.current = { texto, chave: crypto.randomUUID() }
    return chatService.enviar(cliente, id, texto, lastAttempt.current.chave)
  }, onSuccess: data => {
    client.setQueryData(['chat-conversa', cliente, data.id], data); setDraft(''); lastAttempt.current = null
    void client.invalidateQueries({ queryKey: ['chat-conversas', cliente] })
  }, onError: () => { void client.invalidateQueries({ queryKey: ['chat-conversa', cliente] }) } })
  const totalMessages = conversa.data?.mensagens.length ?? 0
  useEffect(() => { messagesElement.current?.scrollTo?.({ top: messagesElement.current.scrollHeight, behavior: 'smooth' }) }, [totalMessages, envio.isPending, isOpen])
  const busy = envio.isPending || nova.isPending || conversa.data?.processando === true
  const error = lista.error ?? conversa.error ?? envio.error ?? nova.error ?? preferencias.error
  const sendMessage = (event: FormEvent) => { event.preventDefault(); if (draft.trim() && !busy) envio.mutate(draft.trim()) }
  return <aside className="ai-help" aria-label="Ajuda por inteligência artificial">
    {isOpen && <section className="ai-help__panel" id="ai-help-panel" role="dialog" aria-label="Assistente de hardware">
      <header className="ai-help__header"><span className="ai-help__avatar" aria-hidden="true">IA</span><div><strong>Assistente Tech Store</strong><small>{status.data?.disponivel ? <><i aria-hidden="true" /> Assistente disponível</> : status.isFetching ? 'Conectando ao assistente…' : 'Verificando conexão'}</small></div><button type="button" onClick={() => setIsOpen(false)} aria-label="Fechar chat">×</button></header>
      <div className="ai-help__toolbar"><select aria-label="Conversa" disabled={busy} value={conversaId ?? ''} onChange={event => { setSelected(event.target.value); envio.reset() }}><option value="" disabled>Nova conversa</option>{lista.data?.map(c => <option key={c.id} value={c.id}>{c.titulo}</option>)}</select><button type="button" disabled={busy} onClick={() => nova.mutate()}>Nova</button><button type="button" disabled={busy} onClick={() => setShowPreferences(value => !value)}>Preferências</button></div>
      {showPreferences && preferencias.data ? <Preferencias key={JSON.stringify(preferencias.data)} cliente={cliente} valor={preferencias.data} fechar={() => setShowPreferences(false)} /> : <>
        <div className="ai-help__messages" ref={messagesElement} aria-live="polite" aria-busy={busy}>
          <p className="ai-help__notice">Recomendações com base no seu perfil e no catálogo da Tech Store.</p>
          {(lista.isLoading || conversa.isLoading) && <span className="ai-help__loading"><CircularProgress size={18} />Carregando conversa…</span>}
          {!totalMessages && !lista.isLoading && !conversa.isLoading && <p className="ai-help__welcome">Olá! Informe o que você procura, como pretende usar o computador e seu orçamento.</p>}
          {conversa.data?.mensagens.map(m => <Message key={m.id} mensagem={m} cliente={cliente} conversa={conversaId!} />)}
          {busy && <span className="ai-help__loading" role="status"><CircularProgress size={18} />Consultando hardware para você…</span>}
          {error && <Alert severity="error">{errorMessage(error)}</Alert>}
          {status.data && !status.data.disponivel && <Alert severity="warning">{status.data.mensagem}</Alert>}
        </div>
        <form className="ai-help__composer" onSubmit={sendMessage}><label className="sr-only" htmlFor="ai-help-message">Mensagem para o assistente</label><input id="ai-help-message" value={draft} maxLength={1000} onChange={event => setDraft(event.target.value)} disabled={busy} placeholder="Pergunte sobre um componente" /><button type="submit" disabled={busy || !draft.trim() || lista.isError || conversa.isError} aria-label="Enviar mensagem">➤</button></form>
      </>}
    </section>}
    <button className="ai-help__launcher" type="button" aria-controls="ai-help-panel" aria-expanded={isOpen} onClick={() => setIsOpen(value => !value)}><span aria-hidden="true">✦</span>{isOpen ? 'Fechar chat' : 'Ajuda com IA'}</button>
  </aside>
}

export function AiChat() {
  const { activeCustomerId, isAdminProfile } = useDemoStore()
  return activeCustomerId && !isAdminProfile ? <CustomerChat key={activeCustomerId} cliente={activeCustomerId} /> : null
}
