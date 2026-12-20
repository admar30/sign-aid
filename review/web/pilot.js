'use strict';
const by = id => document.getElementById(id);
const fragment = new URLSearchParams(location.hash.slice(1));
const token = fragment.get('review') || fragment.get('leave');
const leave = fragment.has('leave');
if (token) history.replaceState(null, '', '/');
let build;

async function request(path, data, bearer) {
  const headers = {'Content-Type': 'application/json'};
  if (bearer) headers.Authorization = 'Bearer ' + bearer;
  const response = await fetch(path, {method: 'POST', headers, body: JSON.stringify(data), credentials: 'omit'});
  if (response.status === 403 || response.status === 409) throw Error('This invitation has expired, changed or been revoked. Ask the organiser for a fresh link.');
  if (response.status === 429) throw Error('Too many requests. Try again in one minute.');
  if (response.status === 400) throw Error('Check your choices and leave out links, long numbers and email addresses in feedback.');
  if (!response.ok) throw Error('Could not save this request. Please try again.');
  return path === '/apk' ? response.blob() : response.json();
}

function message(title, more) {
  for (const id of ['public', 'review', 'link', 'leave']) by(id).hidden = true;
  by('receipt').hidden = false;
  by('message').textContent = title;
  by('more').textContent = more;
  by('message').focus();
}

function hook(id, action) {
  const form = by(id);
  form.addEventListener('submit', async e => {
    e.preventDefault();
    const button = form.querySelector('button');
    const status = form.querySelector('.status');
    if (button.disabled) return;
    button.disabled = true;
    status.classList.remove('error');
    status.textContent = 'Working…';
    try {
      const data = Object.fromEntries(new FormData(form));
      data.consent = form.elements.consent.checked;
      status.textContent = await action(data) || '';
      form.reset();
    } catch (err) {
      status.classList.add('error');
      status.textContent = err.message;
    } finally {
      button.disabled = false;
    }
  });
}
hook('signup', async data => {
  const result = await request('/join', data);
  message('Thanks for your interest.', 'The organiser reviews requests privately. For a new registration, copy this link now to withdraw later. For a duplicate, only the original link works.');
  by('link').href = location.origin + '/#leave=' + result.receipt;
  by('link').textContent = by('link').href;
  by('link').hidden = false;
});
by('link').onclick = e => {
  e.preventDefault();
  location.replace(by('link').href);
  location.reload();
};
hook('download', async data => {
  const blob = await request('/apk', {build, consent: data.consent}, token);
  const sum = await crypto.subtle.digest('SHA-256', await blob.arrayBuffer());
  const hex = Array.from(new Uint8Array(sum), n => n.toString(16).padStart(2, '0')).join('');
  if (hex !== build) throw Error('The APK does not match your invitation. Download stopped.');
  const a = document.createElement('a');
  a.href = URL.createObjectURL(blob);
  a.download = 'SignAid-pilot.apk';
  a.click();
  setTimeout(() => URL.revokeObjectURL(a.href), 60000);
  return 'File verified. Keep this page open or reopen your original invitation for feedback.';
});
const trial = by('trial');
const shown = trial.elements.shown, judgement = trial.elements.judgement;
shown.onchange = () => {
  const missed = shown.value === 'No match';
  for (const option of judgement.options) {
    if (option.value) option.disabled = missed !== (option.value === 'No suggestion');
  }
  judgement.value = missed ? 'No suggestion' : '';
};
hook('trial', async data => {
  await request('/trial', {...data, build}, token);
  for (const option of judgement.options) option.disabled = false;
  for (const id of ['find-intended','find-shown']) {
    by(id).value = '';
    by(id).dispatchEvent(new Event('input'));
  }
  return 'Attempt saved. Thank you. You can report another attempt above.';
});
for (const id of ['leave', 'withdraw']) by(id).onclick = async () => {
  if (!confirm('Permanently withdraw and delete the records for this link?')) return;
  try {
    await request('/leave', {}, token);
    message('Withdrawal processed.', 'Any active record for this link has been deleted.');
  } catch (err) { alert(err.message); }
};

async function start() {
  if (!token) {
    by('public').hidden = false;
    if (location.hash === '#join') by('join').scrollIntoView();
    return;
  }
  if (leave) {
    message('Withdraw your signup', 'This removes the email registered with the original signup link. Reviews have their own withdrawal option.');
    by('leave').hidden = false;
    return;
  }
  try {
    const info = await request('/check', {}, token);
    build = info.build;
    by('hash').textContent = 'SHA-256  ' + build;
    by('download-button').textContent = 'Download pilot · ' + (info.size/1e6).toFixed(1) + ' MB';
    for (const [key, items] of Object.entries(info.choices)) {
      const select = trial.elements[key];
      const search = by('find-' + key);
      function fill() {
        const query = search ? search.value.trim().toLowerCase() : '';
        const fixed = ['No match','Unlisted sign','No signing'];
        const matches = items.filter(item => !fixed.includes(item) && item.toLowerCase().includes(query));
        const result = items.filter(item => fixed.includes(item)).concat(matches);
        const options = document.createDocumentFragment();
        options.append(new Option(matches.length || !search ? 'Choose one' : 'No label found', '', true, true));
        for (const item of result) options.append(new Option(item, item));
        select.replaceChildren(options);
        if (select === shown) shown.onchange();
      }
      fill();
      if (search) search.addEventListener('input', fill);
    }
    by('review').hidden = false;
  } catch (err) {
    message('Review unavailable', err.message);
  }
}
window.addEventListener('hashchange', () => {
  if (/^#(review|leave)=/.test(location.hash)) location.reload();
});
start();
