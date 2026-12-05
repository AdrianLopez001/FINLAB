// FinLab ATM: zooms into the ATM screen when the user taps "Access".
// The open state lives in the URL (#atm), so it survives the redirect
// after a deposit or withdrawal. Sign-in and sign-up pages start open.

const scene = document.querySelector('.scene');
const atm = document.querySelector('.atm');
const screen = document.querySelector('.screen');

/** Scales and moves the ATM so its screen fills most of the window. */
function zoomToScreen() {
    atm.style.transform = 'none';
    const atmBox = atm.getBoundingClientRect();
    const screenBox = screen.getBoundingClientRect();
    const scale = Math.min(window.innerWidth * 0.94 / screenBox.width,
                           window.innerHeight * 0.9 / screenBox.height);
    const screenX = screenBox.left - atmBox.left;
    const screenY = screenBox.top - atmBox.top;
    const x = (window.innerWidth - screenBox.width * scale) / 2 - atmBox.left - screenX * scale;
    const y = (window.innerHeight - screenBox.height * scale) / 2 - atmBox.top - screenY * scale;
    atm.style.transform = `translate(${x}px, ${y}px) scale(${scale})`;
}

function open(animated) {
    if (!animated) {
        atm.style.transition = 'none';
    }
    scene.classList.add('open');
    zoomToScreen();
    if (!animated) {
        atm.offsetHeight; // apply the position before turning the animation back on
        atm.style.transition = '';
    }
}

const access = document.querySelector('.btn-access');
if (access) {
    access.addEventListener('click', (event) => {
        if (access.dataset.href) {
            // Signed out: zoom in first, then go to the sign-in screen.
            event.preventDefault();
            zoomToScreen();
            setTimeout(() => { location.href = access.dataset.href; }, 650);
            return;
        }
        history.replaceState(null, '', '#atm');
        open(true);
    });
}

window.addEventListener('resize', () => {
    if (scene.classList.contains('open')) {
        open(false);
    }
});

// After the first click, block the buttons so a form isn't sent twice.
document.querySelectorAll('form').forEach(form => form.addEventListener('submit', () => {
    setTimeout(() => form.querySelectorAll('button').forEach(b => b.disabled = true), 0);
}));

if (location.hash === '#atm' || scene.dataset.open === 'true') {
    open(false);
}
