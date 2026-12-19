// All requests go to the Spring Boot server that serves this page.
const $ = (id) => document.getElementById(id);
const state = { page: 'concerts', items: [], artistId: null, venueId: null, version: 0 };
const dialog = $('booking-dialog');
const money = (n) => new Intl.NumberFormat('en-NL', {style: 'currency', currency: 'EUR'}).format(Number(n));
const dateLabel = (date) => new Date(date + 'T12:00:00').toLocaleDateString('en-GB', {day: 'numeric', month: 'short', year: 'numeric'});
const today = () => { const d = new Date(); return [d.getFullYear(), String(d.getMonth()+1).padStart(2,'0'), String(d.getDate()).padStart(2,'0')].join('-'); };
// Escape database text before inserting it into HTML.
const esc = (value) => String(value ?? '').replace(/[&<>"']/g, c => ({'&':'&amp;','<':'&lt;','>':'&gt;','"':'&quot;',"'":'&#39;'}[c]));
const posterClass = (genre) => ['rock','pop','edm'].includes(String(genre).toLowerCase()) ? String(genre).toLowerCase() : '';
let localIds = [];
try { const saved = JSON.parse(localStorage.getItem('stagepass-bookings') || '[]'); if (Array.isArray(saved)) localIds = saved.filter(Number.isSafeInteger); } catch {}
function saveIds() { try { localStorage.setItem('stagepass-bookings', JSON.stringify(localIds)); } catch {} }

// A shared helper for GET, POST and DELETE, including server error messages.
async function api(url, options = {}) {
    const response = await fetch('/api' + url, {
        ...options,
        headers: { Accept: 'application/json', ...(options.body ? {'Content-Type': 'application/json'} : {}), ...options.headers }
    });
    if (!response.ok) {
        const data = await response.json().catch(() => ({}));
        const details = data.errors ? ': ' + Object.values(data.errors).join('; ') : '';
        const error = new Error((data.message || 'Request failed (' + response.status + ')') + details);
        error.status = response.status;
        throw error;
    }
    return response.status === 204 ? null : response.json();
}

function message(text, error = false, retry = false) {
    $('status').innerHTML = '<div class="message ' + (error ? 'error' : '') + '">' + esc(text) + (retry ? ' <button class="secondary" id="retry">Try again</button>' : '') + '</div>';
    if (retry) $('retry').onclick = () => load();
}

async function navigate(page, artistId = null, venueId = null) {
    state.page = page; state.artistId = artistId; state.venueId = venueId;
    $('search').value = ''; $('genre').value = ''; $('date-filter').value = 'upcoming';
    document.querySelectorAll('[data-page]').forEach(button => button.classList.toggle('active', button.dataset.page === page));
    $('hero').hidden = page !== 'concerts' || artistId !== null || venueId !== null;
    $('controls').hidden = page === 'bookings';
    $('genre').hidden = page !== 'concerts';
    $('date-filter').hidden = page !== 'concerts';
    $('search').placeholder = {concerts:'Search concerts, artists or venues',artists:'Search artists',venues:'Search venues'}[page] || 'Search';
    $('section-kicker').textContent = {concerts:'FIND YOUR NEXT SHOW', artists:'DISCOVER THE LINEUP', venues:'EXPLORE THE CITY', bookings:'YOUR TICKETS'}[page];
    await load();
}
async function load() {
    const version = ++state.version;
    const page = state.page;
    $('cards').innerHTML = ''; $('count').textContent = ''; $('section-title').textContent = {concerts: 'Concerts', artists:'Artists', venues:'Venues', bookings:'My bookings'}[page];
    message('Loading from StagePass…');
    try {
        let items;
        if (page === 'bookings') {
            // Only show bookings created in this browser; do not fetch everyone’s personal data.
            const results = await Promise.all(localIds.map(async id => {
                try { return await api('/bookings/' + id); }
                catch (e) { if (e.status === 404) return null; throw e; }
            }));
            items = results.filter(Boolean);
        } else if (page === 'concerts') {
            const path = state.artistId !== null ? '/concerts/artist/' + state.artistId : $('date-filter').value === 'upcoming' && state.venueId === null ? '/concerts/upcoming' : '/concerts';
            items = await api(path);
            if (state.venueId !== null) items = items.filter(c => c.venue?.id === state.venueId);
        } else {
            items = await api('/' + page);
        }
        if (version !== state.version) return;
        state.items = items;
        if (page === 'concerts') {
            const value = $('genre').value;
            const genres = [...new Set(items.map(c => c.artist?.genre).filter(Boolean))].sort();
            $('genre').innerHTML = '<option value="">All genres</option>' + genres.map(g => '<option value="' + esc(g) + '">' + esc(g) + '</option>').join('');
            $('genre').value = genres.includes(value) ? value : '';
        }
        render();
    } catch (e) {
        if (version !== state.version) return;
        state.items = [];
        message('Could not load data. Make sure Spring Boot and MySQL are running. ' + e.message, true, true);
    }
}
function poster(name, genre, label) {
    return '<div class="poster ' + posterClass(genre) + '"><span class="poster-label">' + esc(label) + '</span><span class="poster-name">' + esc(name) + '</span></div>';
}
function concertCard(c) {
    const past = c.date < today(), available = c.availableSeats > 0;
    const seats = past ? 'Past concert' : !available ? 'Sold out' : c.availableSeats <= 20 ? 'Only ' + c.availableSeats + ' tickets left' : c.availableSeats.toLocaleString() + ' tickets available';
    return '<article class="card">' + poster(c.artist?.name || c.title, c.artist?.genre, c.artist?.genre || 'LIVE MUSIC') +
        '<div class="card-body"><span class="date">' + esc(dateLabel(c.date)) + '</span><h3>' + esc(c.title) + '</h3><p class="muted">' + esc(c.venue?.name) + ' · ' + esc(c.venue?.city) + '</p><span class="availability ' + (c.availableSeats <= 20 ? 'low' : '') + '">' + esc(seats) + '</span>' +
        '<div class="card-bottom"><div class="price">' + money(c.ticketPrice) + '<small>per ticket</small></div><button class="primary" data-book="' + Number(c.id) + '" ' + (past || !available ? 'disabled' : '') + '>' + (past ? 'Event ended' : !available ? 'Sold out' : 'Get tickets ↗') + '</button></div></div></article>';
}
function artistCard(a) {
    return '<article class="card">' + poster(a.name,a.genre,a.genre || 'ARTIST') + '<div class="card-body"><h3>'+esc(a.name)+'</h3><p class="muted">'+esc(a.bio)+'</p><div class="card-bottom"><button class="primary" data-artist="'+Number(a.id)+'">View concerts ↗</button></div></div></article>';
}
function venueCard(v) {
    return '<article class="card">' + poster(v.name,'','VENUE') + '<div class="card-body"><h3>'+esc(v.name)+'</h3><p class="muted">'+esc(v.city)+' · '+Number(v.capacity).toLocaleString()+' seats</p><div class="card-bottom"><button class="primary" data-venue="'+Number(v.id)+'">View concerts ↗</button></div></div></article>';
}
function bookingCard(b) {
    return '<article class="card booking-card"><div class="card-body"><span class="date">Booking #'+Number(b.id)+'</span><h3>'+esc(b.concert?.title)+'</h3><p class="muted">'+esc(b.customerName)+' · '+Number(b.numberOfTickets)+' ticket(s)</p><p class="muted">Booked '+esc(dateLabel(b.bookingDate))+'</p><div class="card-bottom"><div class="price">'+money(b.totalPrice)+'</div><button class="secondary danger" data-cancel="'+Number(b.id)+'">Cancel booking</button></div></div></article>';
}
function render() {
    const page = state.page, query = $('search').value.trim().toLowerCase(), genre = $('genre').value;
    let list = state.items.slice();
    $('status').innerHTML = '';
    if (page === 'concerts') {
        if ($('date-filter').value === 'upcoming') list = list.filter(c => c.date >= today());
        if (genre) list = list.filter(c => c.artist?.genre === genre);
        list = list.filter(c => [c.title,c.artist?.name,c.venue?.name,c.venue?.city,c.artist?.genre].some(v => String(v || '').toLowerCase().includes(query))).sort((a,b) => a.date.localeCompare(b.date));
        $('section-title').textContent = (state.artistId !== null || state.venueId !== null) ? 'Matching concerts' : $('date-filter').value === 'upcoming' ? 'Upcoming concerts' : 'All concerts';
        if (state.artistId !== null || state.venueId !== null) {
            $('status').innerHTML = '<button class="secondary" id="clear-filter">← All concerts</button>';
            $('clear-filter').onclick = () => navigate('concerts');
        }
    } else if (page !== 'bookings') list = list.filter(a => [a.name,a.genre,a.city].some(v => String(v || '').toLowerCase().includes(query)));
    $('count').textContent = list.length + ' ' + (page === 'concerts' ? 'shows' : page);
    $('cards').innerHTML = list.map({concerts:concertCard,artists:artistCard,venues:venueCard,bookings:bookingCard}[page]).join('');
    if (!list.length) message(page === 'bookings' ? 'No bookings made in this browser yet. Explore concerts to book tickets.' : 'No matching results. Try another search or filter.');
}
function openDialog(html) { $('dialog-content').innerHTML = html; if (!dialog.open) dialog.showModal(); }
function dialogTitle(title) { return '<div class="dialog-top"><h2>'+esc(title)+'</h2><button class="close" data-close aria-label="Close">×</button></div>'; }
async function book(id) {
    openDialog('<div class="dialog-body">'+dialogTitle('Loading concert…')+'</div>');
    try {
        const c = await api('/concerts/' + id);
        if (!dialog.open) return;
        if (c.availableSeats < 1 || c.date < today()) throw new Error('This concert is no longer available.');
        const max = Math.min(10,c.availableSeats);
        openDialog('<div class="dialog-body">'+dialogTitle(c.title)+'<p class="muted">'+esc(dateLabel(c.date))+' · '+esc(c.venue?.name)+'</p><p class="availability">'+c.availableSeats+' available · '+money(c.ticketPrice)+' each</p><form id="booking-form"><div class="form-grid"><label>Full name<input name="customerName" autocomplete="name" required maxlength="150"></label><label>Email address<input name="customerEmail" type="email" autocomplete="email" required maxlength="254"></label><label>Number of tickets<input id="quantity" name="numberOfTickets" type="number" min="1" max="'+max+'" value="1" required></label></div><div class="total"><span>Estimated total</span><strong id="estimate">'+money(c.ticketPrice)+'</strong></div><p id="form-error" class="error" role="alert"></p><button class="primary wide" type="submit">Confirm booking</button><p class="muted">Demo booking only. No payment is collected.</p></form></div>');
        $('quantity').oninput = () => $('estimate').textContent = money(c.ticketPrice * Number($('quantity').value));
        $('booking-form').onsubmit = async event => {
            event.preventDefault();
            const form = event.currentTarget, submit = form.querySelector('button[type=submit]');
            const data = new FormData(form);
            // Send only the values the backend needs. It calculates the final total and booking date.
            const body = {customerName: String(data.get('customerName')).trim(), customerEmail: String(data.get('customerEmail')).trim(), numberOfTickets: Number(data.get('numberOfTickets')), concert: {id: c.id}};
            if (!body.customerName) { $('form-error').textContent = 'Enter your name.'; return; }
            submit.disabled = true; submit.textContent = 'Booking…'; $('form-error').textContent = '';
            try {
                const booking = await api('/bookings', {method:'POST', body:JSON.stringify(body)});
                if (!localIds.includes(booking.id)) localIds.push(booking.id);
                saveIds();
                if (dialog.open) openDialog('<div class="dialog-body">'+dialogTitle('Booking confirmed!')+'<div class="success">✓</div><p>Your booking has been saved by StagePass.</p><div class="booking-ref"><strong>Booking #'+Number(booking.id)+'</strong><p>'+esc(booking.concert?.title)+' · '+Number(booking.numberOfTickets)+' ticket(s)</p><strong>'+money(booking.totalPrice)+'</strong><p class="muted">This total comes from the backend.</p></div><button class="primary wide" id="view-booking">View my bookings</button></div>');
                if ($('view-booking')) $('view-booking').onclick = () => { dialog.close(); navigate('bookings'); };
                await load();
            } catch (e) {
                if ($('form-error')) $('form-error').textContent = e.message;
                submit.disabled = false; submit.textContent = 'Confirm booking';
            }
        };
    } catch(e) { if (dialog.open) openDialog('<div class="dialog-body">'+dialogTitle('Cannot book concert')+'<p class="error">'+esc(e.message)+'</p></div>'); }
}
async function cancel(id) {
    openDialog('<div class="dialog-body">'+dialogTitle('Cancel booking #'+id+'?')+'<p>This removes the booking from the database. Your current backend does not restore available seats after cancellation.</p><p id="cancel-error" class="error" role="alert"></p><button class="primary wide" id="confirm-cancel">Yes, cancel booking</button></div>');
    $('confirm-cancel').onclick = async () => {
        $('confirm-cancel').disabled = true;
        try {
            await api('/bookings/' + id, {method:'DELETE'});
            localIds = localIds.filter(n => n !== id); saveIds();
            dialog.close(); await load();
        } catch(e) { if ($('cancel-error')) $('cancel-error').textContent = e.message; if ($('confirm-cancel')) $('confirm-cancel').disabled = false; }
    };
}
document.querySelectorAll('[data-page]').forEach(b => b.onclick = () => navigate(b.dataset.page));
document.querySelectorAll('.logo').forEach(a => a.onclick = event => { event.preventDefault(); navigate('concerts'); window.scrollTo({top:0,behavior:'smooth'}); });
$('explore').onclick = () => $('content').scrollIntoView({behavior:'smooth'});
$('search').oninput = render; $('genre').onchange = render; $('date-filter').onchange = load;
$('cards').onclick = event => {
    const b = event.target.closest('button'); if (!b) return;
    if (b.dataset.book) book(Number(b.dataset.book));
    if (b.dataset.artist) navigate('concerts', Number(b.dataset.artist));
    if (b.dataset.venue) navigate('concerts', null, Number(b.dataset.venue));
    if (b.dataset.cancel) cancel(Number(b.dataset.cancel));
};
dialog.onclick = e => { if (e.target.closest('[data-close]')) dialog.close(); };
navigate('concerts');
