const conversation = document.getElementById('conversation');
const form = document.getElementById('chatForm');
const input = document.getElementById('messageInput');
const sendButton = form.querySelector('.send-button');
const historyList = document.getElementById('historyList');
const intro = document.getElementById('intro');

// 최근 대화는 이 브라우저에만 저장
// 형식: [{id, title, lastMovie, messages: [{role: 'user', text} | {role: 'assistant', data}]}]
const STORAGE_KEY = 'movieBotChats';
const MAX_CHATS = 10;

let chats = loadChats();
let chat = newChat();
let waiting = false;

function newChat(){ return {id: Date.now(), title: '', lastMovie: null, messages: []}; }

function loadChats(){
  try{
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY));
    return Array.isArray(saved) ? saved : [];
  }catch(e){ return []; }
}

function saveChat(target){
  chats = [target, ...chats.filter(c => c.id !== target.id)].slice(0, MAX_CHATS);
  try{ localStorage.setItem(STORAGE_KEY, JSON.stringify(chats)); }catch(e){ /* 저장 공간이 없으면 저장하지 않음 */ }
  renderHistory();
}

function renderHistory(){
  historyList.innerHTML = chats.length
    ? chats.map(c => `<button class="history-item${c.id === chat.id ? ' active' : ''}" data-chat="${esc(c.id)}">${esc(c.title)}</button>`).join('')
    : '<div class="history-empty">아직 대화가 없어요</div>';
}

function openChat(target){
  chat = target;
  conversation.replaceChildren();
  if(chat.messages.length === 0) conversation.append(intro);
  chat.messages.forEach(m => m.role === 'user' ? addUserMessage(m.text) : addAssistant(m.data));
  renderHistory();
}

function esc(text='') {
  return String(text).replace(/[&<>'"]/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;',"'":'&#39;','"':'&quot;'}[c]));
}

// 답변의 **굵은 글씨**만 HTML로 변환
function formatAnswer(text){ return esc(text).replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>'); }

// 마지막 질문이 화면 위쪽에 오도록 이동 (답변을 처음부터 읽을 수 있음)
function scrollToLastQuestion(){
  const questions = conversation.querySelectorAll('.message.user');
  questions[questions.length - 1]?.scrollIntoView({block:'start'});
}

function addUserMessage(text){
  intro.remove();
  conversation.insertAdjacentHTML('beforeend', `
    <div class="message user"><div class="bubble user-bubble">${esc(text)}</div></div>`);
  scrollToLastQuestion();
}

function addTyping(){
  conversation.insertAdjacentHTML('beforeend', `
    <div class="message" id="typing"><div class="assistant-row">
      <div class="assistant-icon">◉</div><div class="assistant-copy typing">영화를 찾는 중이에요…</div>
    </div></div>`);
  scrollToLastQuestion();
}

function addAssistant(data){
  const cards = (data.movies || []).map(m => `
    <a class="movie-card" href="${esc(m.tmdbUrl)}" target="_blank" rel="noopener noreferrer">
      ${m.posterUrl ? `<img class="movie-poster" src="${esc(m.posterUrl)}" alt="${esc(m.title)} 포스터" loading="lazy">` : '<div class="movie-poster placeholder">포스터 없음</div>'}
      <div class="movie-card-body">
        <h3>${esc(m.title)}</h3>
        <div class="movie-meta">${esc(m.meta)}</div>
        <p>${esc(m.description)}</p>
      </div>
    </a>`).join('');
  conversation.insertAdjacentHTML('beforeend', `
    <div class="message"><div class="assistant-row">
      <div class="assistant-icon">◉</div>
      <div><div class="assistant-copy">${formatAnswer(data.answer)}</div>${cards ? `<div class="movie-grid">${cards}</div>` : ''}</div>
    </div></div>`);
  scrollToLastQuestion();
}

async function sendMessage(text){
  const value = text.trim();
  if(!value || waiting) return;

  const current = chat;   // 답변을 기다리는 동안 다른 대화를 열어도 원래 대화에 저장
  waiting = true;
  sendButton.disabled = true;
  current.title ||= value;
  current.messages.push({role:'user', text:value});
  addUserMessage(value);
  saveChat(current);
  input.value = '';
  input.style.height = 'auto';
  addTyping();

  let data;
  try{
    const res = await fetch('/api/chat', {
      method:'POST',
      headers:{'Content-Type':'application/json'},
      body:JSON.stringify({message:value, lastMovie:current.lastMovie})
    });
    if(!res.ok) throw new Error(`request failed: ${res.status}`);
    data = await res.json();
    // 한 편에 대한 답변이면 다음 질문에서 "감독은?"처럼 이어서 물을 수 있게 기억
    current.lastMovie = data.movies.length === 1 ? data.movies[0].title : null;
  }catch(e){
    data = {answer:'응답을 불러오지 못했어요. 서버와 Ollama가 실행 중인지 확인해주세요.', movies:[]};
  }

  document.getElementById('typing')?.remove();
  current.messages.push({role:'assistant', data});
  if(chat === current) addAssistant(data);
  saveChat(current);
  waiting = false;
  sendButton.disabled = false;
}

form.addEventListener('submit', e => { e.preventDefault(); sendMessage(input.value); });
input.addEventListener('keydown', e => {
  // isComposing: 한글 조합 중에 누른 Enter는 전송하지 않음
  if(e.key === 'Enter' && !e.shiftKey && !e.isComposing){ e.preventDefault(); sendMessage(input.value); }
});
input.addEventListener('input', () => {
  input.style.height = 'auto';
  input.style.height = Math.min(input.scrollHeight, 140) + 'px';
});

document.querySelectorAll('[data-prompt]').forEach(btn => btn.addEventListener('click', () => sendMessage(btn.dataset.prompt)));
document.getElementById('newChat').addEventListener('click', () => openChat(newChat()));
historyList.addEventListener('click', e => {
  const target = chats.find(c => String(c.id) === e.target.dataset.chat);
  if(target) openChat(target);
});

renderHistory();
