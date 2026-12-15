const conversation = document.getElementById('conversation');
const form = document.getElementById('chatForm');
const input = document.getElementById('messageInput');
const sendButton = form.querySelector('.send-button');
const historyList = document.getElementById('historyList');
const sidebar = document.getElementById('sidebar');
const menuButton = document.getElementById('menuButton');
const clearHistory = document.getElementById('clearHistory');
const intro = document.getElementById('intro');
const suggestions = document.getElementById('suggestions');

// 첫 화면 추천 문구 [버튼 글자, 실제 질문]. 새 대화를 열 때마다 이 중 4개를 무작위로 표시
const SUGGESTION_COUNT = 4;
const SUGGESTIONS = [
  ['생각할 거리가 많은 SF', '생각할 거리가 많은 SF 영화 추천해줘'],
  ['데이트용 로맨스', '데이트할 때 보기 좋은 로맨스 영화 추천해줘'],
  ['스토리 좋은 공포', '무섭지만 스토리 좋은 공포 영화 추천해줘'],
  ['인터스텔라 같은 영화', '인터스텔라 같은 영화 추천해줘'],
  ['기생충 같은 영화', '기생충 같은 영화 추천해줘'],
  ['실컷 웃을 수 있는 코미디', '실컷 웃을 수 있는 코미디 영화 추천해줘'],
  ['반전 있는 스릴러', '반전 있는 스릴러 영화 추천해줘'],
  ['온 가족이 볼 애니메이션', '온 가족이 함께 볼 애니메이션 영화 추천해줘'],
  ['몰입되는 한국 범죄 영화', '한국 범죄 영화 추천해줘'],
  ['눈물 나는 감동 드라마', '눈물 나는 감동 드라마 영화 추천해줘'],
  ['시원한 액션', '시원한 액션 영화 추천해줘'],
  ['우주가 배경인 영화', '우주 영화 추천해줘'],
  ['시간여행 영화', '시간여행 하는 영화 추천해줘'],
  ['공룡이 나오는 영화', '공룡이 나오는 영화 추천해줘'],
  ['좀비가 나오는 영화', '좀비가 나오는 영화 추천해줘'],
  ['인셉션은 어떤 영화?', '인셉션 줄거리 알려줘']
];

// 최근 대화는 이 브라우저에만 저장
// 형식: [{id, title, messages: [{role: 'user', text} | {role: 'assistant', data}]}]
const STORAGE_KEY = 'movieBotChats';
const MAX_CHATS = 10;
const HISTORY_TURNS = 4;   // 질문과 함께 보낼 이전 대화 수

let chats = loadChats();
let chat = newChat();
let waiting = false;

function newChat(){ return {id: Date.now(), title: '', messages: []}; }

// 서버가 "감독은 누구야?" 같은 질문의 영화를 알아낼 수 있도록 이전 질문과 답변을 정리
function getHistory(target){
  const turns = [];
  target.messages.forEach((m, i) => {
    const answer = target.messages[i + 1];
    if(m.role !== 'user' || answer?.role !== 'assistant' || answer.data.failed) return;
    turns.push({
      question: m.text,
      answer: answer.data.answer,
      movies: (answer.data.movies || []).map(({title, releaseDate}) => ({title, releaseDate}))
    });
  });
  return turns.slice(-HISTORY_TURNS);
}

function loadChats(){
  try{
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY));
    return Array.isArray(saved) ? saved : [];
  }catch(e){ return []; }
}

function saveChat(target){
  if(target.deleted) return;
  chats = [target, ...chats.filter(c => c.id !== target.id)].slice(0, MAX_CHATS);
  storeChats();
  renderHistory();
}

function storeChats(){
  try{ localStorage.setItem(STORAGE_KEY, JSON.stringify(chats)); }catch(e){ /* 저장 공간이 없으면 저장하지 않음 */ }
}

function deleteChats(targets){
  targets.forEach(c => c.deleted = true);   // 답변을 기다리던 대화가 다시 저장되지 않게 표시
  chats = chats.filter(c => !c.deleted);
  storeChats();
  if(chat.deleted) openChat(newChat());
  else renderHistory();
}

function renderHistory(){
  clearHistory.hidden = chats.length === 0;
  historyList.innerHTML = chats.length
    ? chats.map(c => `
      <div class="history-row${c.id === chat.id ? ' active' : ''}">
        <button class="history-item" data-chat="${esc(c.id)}">${esc(c.title)}</button>
        <button class="history-delete" data-delete="${esc(c.id)}" aria-label="${esc(c.title)} 대화 지우기" title="지우기">×</button>
      </div>`).join('')
    : '<div class="history-empty">아직 대화가 없어요</div>';
}

function renderSuggestions(){
  const pool = [...SUGGESTIONS];
  // 남은 문구 중 하나씩 무작위로 꺼내 중복 없이 선택
  const picked = Array.from({length: SUGGESTION_COUNT}, () => pool.splice(Math.floor(Math.random() * pool.length), 1)[0]);
  suggestions.innerHTML = picked.map(([label, prompt]) => `<button data-prompt="${esc(prompt)}">${esc(label)}</button>`).join('');
}

// 휴대폰에서는 왼쪽 메뉴를 버튼으로 열고 닫음 (PC에서는 항상 보임)
function toggleMenu(open){
  sidebar.classList.toggle('open', open);
  menuButton.setAttribute('aria-expanded', open);
}

function openChat(target){
  toggleMenu(false);
  chat = target;
  conversation.replaceChildren();
  if(chat.messages.length === 0){
    renderSuggestions();
    conversation.append(intro);
  }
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
      <div class="assistant-icon">◉</div><div class="assistant-copy typing">생각하는 중이에요…</div>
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
  const history = getHistory(current);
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
      body:JSON.stringify({message:value, history})
    });
    if(!res.ok) throw new Error(`request failed: ${res.status}`);
    data = await res.json();
  }catch(e){
    data = {answer:'응답을 불러오지 못했어요. 서버와 Ollama가 실행 중인지 확인해주세요.', movies:[], failed:true};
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

document.addEventListener('click', e => {
  const button = e.target.closest('[data-prompt]');
  if(button) sendMessage(button.dataset.prompt);
});
document.getElementById('newChat').addEventListener('click', () => openChat(newChat()));
document.getElementById('home').addEventListener('click', () => openChat(newChat()));
historyList.addEventListener('click', e => {
  const {chat: openId, delete: deleteId} = e.target.dataset;
  const target = chats.find(c => String(c.id) === (openId || deleteId));
  if(!target) return;
  if(openId) openChat(target);
  else if(confirm(`'${target.title}' 대화를 지울까요?\n지운 대화는 되돌릴 수 없어요.`)) deleteChats([target]);
});
clearHistory.addEventListener('click', () => {
  if(confirm(`최근 대화 ${chats.length}개를 모두 지울까요?\n지운 대화는 되돌릴 수 없어요.`)) deleteChats([...chats]);
});
menuButton.addEventListener('click', () => toggleMenu(true));
document.getElementById('sidebarBackdrop').addEventListener('click', () => toggleMenu(false));
document.addEventListener('keydown', e => { if(e.key === 'Escape') toggleMenu(false); });

renderSuggestions();
renderHistory();
