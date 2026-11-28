import React, { useEffect, useMemo, useRef, useState } from 'react';
import { createRoot } from 'react-dom/client';
import './styles.css';

const clinicPath = window.location.pathname.match(/^\/c\/([a-z0-9-]+)/i);
const subdomainClinic = window.location.hostname.endsWith('.localhost')
  ? window.location.hostname.slice(0, -'.localhost'.length)
  : '';
const initialClinicSlug = clinicPath?.[1] || subdomainClinic || '';
const pathPrefix = clinicPath ? `/c/${clinicPath[1]}` : '';
const api = (path) => `${pathPrefix}/api/public${path}`;
const slotsPerPage = 12;
const formatDate = (date) => `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`;

async function request(url, options) {
  const response = await fetch(url, options);
  const contentType = response.headers.get('content-type') || '';
  const payload = contentType.includes('application/json') ? await response.json() : await response.text();
  if (!response.ok) {
    const error = new Error(typeof payload === 'string' ? payload : payload.detail || payload.message || payload.error || `Request failed (${response.status})`);
    error.status = response.status;
    throw error;
  }
  return payload;
}

function BookingAssistantChat({ onStartBooking }) {
  const [conversationId] = useState(() => crypto.randomUUID());
  const [messages, setMessages] = useState([
    { role: 'assistant', content: 'Hi! I can explain clinic services and check available appointment times. What can I help you find?' },
  ]);
  const [message, setMessage] = useState('');
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState('');
  const messagesEndRef = useRef(null);

  useEffect(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
  }, [messages, loading]);

  async function sendMessage(event) {
    event.preventDefault();
    const text = message.trim();
    if (!text || loading) return;
    setMessage('');
    setError('');
    setMessages((current) => [...current, { role: 'user', content: text }]);
    setLoading(true);
    try {
      const response = await request(api('/assistant/chat'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ conversationId, message: text }),
      });
      setMessages((current) => [...current, { role: 'assistant', content: response.reply }]);
    } catch (cause) {
      setError(cause.message);
    } finally {
      setLoading(false);
    }
  }

  return (
    <section className="assistant-card" aria-label="Booking assistant">
      <div className="assistant-heading">
        <span className="assistant-icon">✳</span>
        <div><h3>Booking assistant</h3><small>Ask about services or available times</small></div>
      </div>
      <div className="assistant-messages" aria-live="polite">
        {messages.map((item, index) => (
          <div className={`assistant-message ${item.role}`} key={`${item.role}-${index}`}>{item.content}</div>
        ))}
        {loading && <div className="assistant-message assistant">Checking clinic information…</div>}
        <div ref={messagesEndRef} />
      </div>
      {error && <p className="assistant-error" role="alert">{error}</p>}
      <form className="assistant-form" onSubmit={sendMessage}>
        <label className="visually-hidden" htmlFor="assistant-message">Message the booking assistant</label>
        <input id="assistant-message" maxLength="2000" value={message}
          onChange={(event) => setMessage(event.target.value)} placeholder="e.g. What is available next week?" />
        <button type="submit" disabled={loading || !message.trim()} aria-label="Send message">→</button>
      </form>
      <button type="button" className="assistant-booking-link" onClick={onStartBooking}>
        Continue with the booking form
      </button>
      <p className="assistant-privacy">Please don’t share personal or health information here. The assistant can’t place a booking.</p>
    </section>
  );
}

function App() {
  const [clinics, setClinics] = useState([]);
  const [clinic, setClinic] = useState(null);
  const [hostClinicResolved, setHostClinicResolved] = useState(Boolean(initialClinicSlug));
  const [services, setServices] = useState([]);
  const [serviceId, setServiceId] = useState('');
  const [from, setFrom] = useState(() => {
    const tomorrow = new Date();
    tomorrow.setDate(tomorrow.getDate() + 1);
    return formatDate(tomorrow);
  });
  const [to, setTo] = useState(() => {
    const fortnight = new Date();
    fortnight.setDate(fortnight.getDate() + 14);
    return formatDate(fortnight);
  });
  const [slots, setSlots] = useState([]);
  const [slotPage, setSlotPage] = useState(0);
  const [selectedSlot, setSelectedSlot] = useState(null);
  const patientPanelRef = useRef(null);
  const [patient, setPatient] = useState({ name: '', phone: '', email: '', smsConsent: false });
  const [booking, setBooking] = useState(null);
  const [error, setError] = useState('');
  const [notice, setNotice] = useState('');
  const [loading, setLoading] = useState(false);
  const bookingSectionRef = useRef(null);

  const selectedService = useMemo(() => services.find((service) => service.id === serviceId), [services, serviceId]);
  const pageCount = Math.ceil(slots.length / slotsPerPage);
  const pageSlots = slots.slice(slotPage * slotsPerPage, (slotPage + 1) * slotsPerPage);

  useEffect(() => {
    request('/api/public/clinics')
      .then(setClinics)
      .catch((cause) => setError(`Could not load clinic list. Is the API running on port 8080? ${cause.message}`));
  }, []);

  useEffect(() => {
    if (initialClinicSlug) return;
    request('/api/public/clinic-info')
      .then(async (hostClinic) => {
        const hostServices = await request('/api/public/services');
        setClinic(hostClinic);
        setServices(hostServices);
        setServiceId((current) => current || hostServices[0]?.id || '');
      })
      .catch((cause) => {
        if (cause.status !== 404) setError(`Could not load this clinic. ${cause.message}`);
      })
      .finally(() => setHostClinicResolved(true));
  }, []);

  useEffect(() => {
    if (selectedSlot && patientPanelRef.current) {
      patientPanelRef.current.scrollIntoView({ behavior: 'smooth', block: 'center' });
    }
  }, [selectedSlot]);

  useEffect(() => {
    if (!initialClinicSlug) return;
    setLoading(true);
    Promise.all([request(api('/clinic-info')), request(api('/services'))])
      .then(([clinicInfo, clinicServices]) => {
        setClinic(clinicInfo);
        setServices(clinicServices);
        setServiceId((current) => current || clinicServices[0]?.id || '');
        setError('');
      })
      .catch((cause) => setError(`Could not load this clinic. Check its slug and confirm the API is running. ${cause.message}`))
      .finally(() => setLoading(false));
  }, []);

  const clinicBaseHost = clinic && window.location.hostname.toLowerCase().startsWith(`${clinic.slug.toLowerCase()}.`)
    ? window.location.hostname.slice(clinic.slug.length + 1)
    : '';
  const clinicChooserUrl = clinicBaseHost
    ? `${window.location.protocol}//${clinicBaseHost}${window.location.port ? `:${window.location.port}` : ''}/`
    : `${window.location.origin}/`;

  function chooseClinic(slug) {
    if (slug) window.location.assign(`/c/${slug}`);
  }

  async function findSlots(event) {
    event.preventDefault();
    setLoading(true);
    setError('');
    setNotice('');
    setSlots([]);
    setSlotPage(0);
    setSelectedSlot(null);
    setBooking(null);
    try {
      const query = new URLSearchParams({ serviceId, from, to });
      const available = await request(api(`/availability?${query}`));
      setSlots(available);
      if (!available.length) setNotice('No open times were found in this date range. Try different dates or a different service.');
    } catch (cause) {
      setError(cause.message);
    } finally {
      setLoading(false);
    }
  }

  async function bookSlot(event) {
    event.preventDefault();
    if (!selectedSlot) return;
    setLoading(true);
    setError('');
    setNotice('');
    try {
      const created = await request(api('/appointments'), {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ serviceId, providerId: selectedSlot.providerId, startsAt: selectedSlot.startsAt, patient }),
      });
      setBooking(created);
      setSelectedSlot(null);
      setNotice('Appointment booked. A simulated confirmation message was recorded.');
    } catch (cause) {
      setError(cause.message);
      if (cause.message.includes('just taken')) findSlots({ preventDefault() {} });
    } finally {
      setLoading(false);
    }
  }

  async function manageAppointment(action) {
    setLoading(true);
    setError('');
    try {
      const token = booking.manageUrl.split('/').at(-1);
      const result = await request(api(`/manage/${token}/${action}${action === 'cancel' ? '?reason=Patient%20request' : ''}`), { method: 'POST' });
      setBooking((current) => ({ ...current, status: result.status }));
      setNotice(action === 'confirm' ? 'Appointment confirmed.' : 'Appointment cancelled and its time released.');
      if (action === 'cancel') {
        const query = new URLSearchParams({ serviceId, from, to });
        setSlots(await request(api(`/availability?${query}`)));
        setSlotPage(0);
      }
    } catch (cause) {
      setError(cause.message);
    } finally {
      setLoading(false);
    }
  }

  async function bookAnotherAppointment() {
    setLoading(true);
    setError('');
    setNotice('');
    try {
      const query = new URLSearchParams({ serviceId, from, to });
      const available = await request(api(`/availability?${query}`));
      setSlots(available);
      setSlotPage(0);
      setSelectedSlot(null);
      setBooking(null);
      setPatient({ name: '', phone: '', email: '', smsConsent: false });
      setNotice(available.length
        ? 'Choose an available time below to book another appointment.'
        : 'No other open times were found in this date range. Try different dates or a different service.');
    } catch (cause) {
      setError(cause.message);
    } finally {
      setLoading(false);
    }
  }

  if (!initialClinicSlug && !hostClinicResolved) {
    return <main className="chooser-page"><div className="chooser-card">Loading clinic…</div></main>;
  }

  if (!initialClinicSlug && !clinic) {
    return (
      <main className="chooser-page">
        <div className="chooser-card">
          <div className="eyebrow">CLINIC BOOKING POC</div>
          <h1>Choose a clinic</h1>
          <p>Each clinic has its own services, providers, roster and booking availability.</p>
          {error && <div className="alert error">{error}</div>}
          <div className="clinic-list">
            {clinics.map((item) => (
              <button className="clinic-option" key={item.slug} onClick={() => chooseClinic(item.slug)} style={{ '--clinic-color': item.accentColor }}>
                <span className="clinic-mark">{item.name.slice(0, 1)}</span>
                <span><strong>{item.name}</strong><small>{item.slug}.localhost:5173</small></span>
                <span className="arrow">↗</span>
              </button>
            ))}
          </div>
          <div className="hint">Or open a clinic directly: <code>http://localhost:5173/c/sunrise-dental</code></div>
        </div>
      </main>
    );
  }

  const displayedDate = (slot) => new Intl.DateTimeFormat('en-AU', {
    weekday: 'short', day: 'numeric', month: 'short', hour: 'numeric', minute: '2-digit', timeZone: clinic?.timezone || 'Australia/Sydney',
  }).format(new Date(slot.startsAt));

  return (
    <div className="app-shell" style={{ '--clinic-color': clinic?.accentColor || '#176b5b' }}>
      <header className="topbar">
        <a className="brand" href={clinicChooserUrl} aria-label="Choose a clinic">
          <span className="brand-mark">+</span>
          <span>care<span className="brand-light">/</span>book</span>
        </a>
        <a className="switch-clinic" href={clinicChooserUrl}>Switch clinic</a>
      </header>

      <main className="page-content">
        <section className="hero">
          <div className="hero-copy">
            <div className="eyebrow">YOUR LOCAL CARE TEAM</div>
            <h1>{clinic?.name || 'Clinic booking'}</h1>
            <p>{clinic?.description || 'Book your next appointment in a few simple steps.'}</p>
            <div className="clinic-contact"><span>{clinic?.address}</span><span>{clinic?.phone}</span></div>
          </div>
          <div className="hero-stamp"><span>GOOD</span><strong>care</strong><span>STARTS HERE</span></div>
        </section>

        {error && <div className="alert error" role="alert">{error}</div>}
        {notice && <div className="alert success" role="status">{notice}</div>}

        <section className="booking-layout">
          <div className="booking-main" ref={bookingSectionRef}>
            <div className="section-heading"><div><div className="eyebrow">ONLINE APPOINTMENTS</div><h2>Find a time that works</h2></div><span className="step-count">01 — 03</span></div>
            <form className="search-panel" onSubmit={findSlots}>
              <label>What would you like to book?
                <select required value={serviceId} onChange={(event) => setServiceId(event.target.value)}>
                  {services.map((service) => <option value={service.id} key={service.id}>{service.name} · {service.durationMinutes} min · ${Number(service.fee).toFixed(0)}</option>)}
                </select>
              </label>
              <div className="date-fields">
                <label>From<input type="date" required value={from} onChange={(event) => setFrom(event.target.value)} /></label>
                <label>To<input type="date" required value={to} onChange={(event) => setTo(event.target.value)} /></label>
              </div>
              <button className="primary-button" disabled={loading || !serviceId}>{loading ? 'Please wait…' : 'Find available times'} <span>→</span></button>
              <small className="form-note">Times shown in {clinic?.timezone || 'clinic local time'}. Search up to 30 days.</small>
            </form>

            {selectedSlot && !booking && <form className="patient-panel" ref={patientPanelRef} onSubmit={bookSlot}>
              <div className="slots-heading"><h3>Complete your booking</h3><span>Step 3 of 3</span></div>
              <p>{selectedService?.name} with {selectedSlot.providerName} · {displayedDate(selectedSlot)}</p>
              <div className="patient-fields">
                <label>Full name<input required maxLength="160" autoComplete="name" value={patient.name} onChange={(event) => setPatient({ ...patient, name: event.target.value })} /></label>
                <label>Phone<input required maxLength="40" autoComplete="tel" value={patient.phone} onChange={(event) => setPatient({ ...patient, phone: event.target.value })} /></label>
                <label>Email<input type="email" autoComplete="email" value={patient.email} onChange={(event) => setPatient({ ...patient, email: event.target.value })} required={!patient.smsConsent} /></label>
              </div>
              <label className="consent"><input type="checkbox" checked={patient.smsConsent} onChange={(event) => setPatient({ ...patient, smsConsent: event.target.checked })} /> I consent to receive simulated SMS notifications.</label>
              <button className="primary-button" disabled={loading}>{loading ? 'Booking…' : 'Confirm booking'} <span>→</span></button>
            </form>}

            {slots.length > 0 && !booking && <section className="slots-section">
              <div className="slots-heading"><h3>Available appointments</h3><span>{slots.length} times · select one to continue</span></div>
              <div className="slot-grid">
                {pageSlots.map((slot) => {
                  const key = `${slot.providerId}-${slot.startsAt}`;
                  const selected = selectedSlot && selectedSlot.providerId === slot.providerId && selectedSlot.startsAt === slot.startsAt;
                  return <button type="button" className={`slot-card${selected ? ' selected' : ''}`} key={key}
                    aria-pressed={Boolean(selected)} onClick={() => setSelectedSlot(slot)}>
                    <strong>{displayedDate(slot)}</strong><small>{slot.providerName}</small>
                    <span className="slot-action">{selected ? 'Selected ✓' : 'Select time →'}</span>
                  </button>;
                })}
              </div>
              {pageCount > 1 && <nav className="slot-pagination" aria-label="Available appointment pages">
                <button type="button" className="page-button" disabled={slotPage === 0}
                  onClick={() => setSlotPage((page) => page - 1)}>← Previous</button>
                <span>Page {slotPage + 1} of {pageCount}</span>
                <button type="button" className="page-button" disabled={slotPage + 1 >= pageCount}
                  onClick={() => setSlotPage((page) => page + 1)}>Next →</button>
              </nav>}
            </section>}

            {booking && <section className="confirmation-card">
              <span className="check-icon">✓</span><div><div className="eyebrow">APPOINTMENT {booking.status}</div><h3>You’re all booked</h3>
                <p>{booking.serviceName} with {booking.providerName}<br />{displayedDate({ startsAt: booking.startsAt })}</p>
                <div className="manage-actions">
                  <button className="primary-button small" onClick={bookAnotherAppointment} disabled={loading}>
                    {loading ? 'Loading times…' : 'Book another appointment'}
                  </button>
                  {booking.status === 'BOOKED' && <button className="primary-button small" onClick={() => manageAppointment('confirm')} disabled={loading}>Confirm appointment</button>}
                  {['BOOKED', 'CONFIRMED'].includes(booking.status) && <button className="text-button" onClick={() => manageAppointment('cancel')} disabled={loading}>Cancel and release this time</button>}
                </div>
                <a className="manage-link" href={booking.manageUrl} target="_blank" rel="noreferrer">Open secure patient manage link ↗</a>
              </div>
            </section>}
          </div>

          <aside className="booking-aside">
            <div className="aside-card"><div className="aside-icon">✳</div><h3>Simple as 1, 2, 3</h3>
              <ol><li><span>01</span>Choose your service</li><li><span>02</span>Pick a time that suits</li><li><span>03</span>Confirm your details</li></ol>
              <div className="aside-foot">Need a hand? Call us<br /><strong>{clinic?.phone}</strong></div>
            </div>
            <div className="privacy-note"><span>◈</span><p>Your information is used only to manage this demo appointment. Please use fictional details.</p></div>
            <BookingAssistantChat onStartBooking={() => bookingSectionRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' })} />
          </aside>
        </section>
        <footer>Clinic Booking POC <span>•</span> Simulated notifications · Demo data only</footer>
      </main>
    </div>
  );
}

createRoot(document.getElementById('root')).render(<App />);
