// FinLab ATM: zooms into the ATM screen when the user taps "Access".
// The open state lives in the URL (#atm), so it survives the redirect
// after a deposit or withdrawal.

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

function close() {
    scene.classList.remove('open');
    atm.style.transform = 'none';
    history.replaceState(null, '', '/');
}

document.querySelector('.btn-access').addEventListener('click', () => {
    history.replaceState(null, '', '#atm');
    open(true);
});

document.querySelector('.btn-exit').addEventListener('click', close);

window.addEventListener('resize', () => {
    if (scene.classList.contains('open')) {
        open(false);
    }
});

// After the first click, block the buttons so the form isn't sent twice.
document.querySelector('.operation').addEventListener('submit', (event) => {
    setTimeout(() => event.target.querySelectorAll('button').forEach(b => b.disabled = true), 0);
});

if (location.hash === '#atm') {
    open(false);
}
