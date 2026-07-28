// account.js — handles all My Account page tab switching + result detail modal
// Loaded once, deferred, guaranteed available before any onclick fires.

function showSection(sectionId, clickedButton) {
    const sections = document.querySelectorAll('.content-section');
    sections.forEach(section => section.classList.remove('active'));

    const target = document.getElementById(sectionId);
    if (target) {
        target.classList.add('active');
    } else {
        console.error('showSection: no element found with id "' + sectionId + '"');
        return;
    }

    const buttons = document.querySelectorAll('.nav-btn');
    buttons.forEach(btn => btn.classList.remove('active'));

    if (clickedButton) {
        clickedButton.classList.add('active');
    } else {
        const sectionToButtonIndex = {
            profileSection: 0,
            walletSection: 1,
            resultSection: 2,
            checkoutSection: 2,
            shippingSection: 3,
            collectionSection: 4,
            listingSection: 5
        };

        const index = sectionToButtonIndex[sectionId];
        if (index !== undefined && buttons[index]) {
            buttons[index].classList.add('active');
        }
    }
}

function openResultDetailModal(button) {
    const modal = document.getElementById('resultDetailModal');
    if (!modal) return;

    document.getElementById('resultDetailTitle').textContent = button.dataset.title || 'Artwork';
    document.getElementById('resultDetailArtist').textContent = 'by ' + (button.dataset.artist || 'Unknown');
    document.getElementById('resultDetailPrice').textContent = '₹ ' + (button.dataset.price || '0');
    document.getElementById('resultDetailDescription').textContent = button.dataset.description || 'No description available.';
    document.getElementById('resultDetailTechnique').textContent = button.dataset.technique || '—';
    document.getElementById('resultDetailYear').textContent = button.dataset.year || '—';
    document.getElementById('resultDetailSize').textContent = button.dataset.size || '—';
    document.getElementById('resultDetailOrientation').textContent = button.dataset.orientation || '—';

    const imageBox = document.getElementById('resultDetailImage');
    if (imageBox) {
        imageBox.style.backgroundImage = button.dataset.image ? `url('${button.dataset.image}')` : 'none';
    }

    modal.classList.add('show');
}

function closeResultDetailModal() {
    const modal = document.getElementById('resultDetailModal');
    if (modal) modal.classList.remove('show');
}

// Restore correct section on load, based on server-rendered activeSection value
// Reads a data attribute instead of inline th:inline JS, so this file stays a pure static asset.
document.addEventListener('DOMContentLoaded', function () {
    const body = document.body;
    const section = body.dataset.activeSection || 'profile';

    const sectionMap = {
        collection: 'collectionSection',
        wallet: 'walletSection',
        listings: 'listingSection',
        result: 'resultSection',
        checkout: 'checkoutSection',
        shipping: 'shippingSection',
        profile: 'profileSection'
    };

    showSection(sectionMap[section] || 'profileSection');
});