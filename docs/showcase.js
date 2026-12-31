const frame = document.querySelector('figure a')
const photo = frame.querySelector('img')
const captions = {
  'desktop.png': [1440, 1024, photo.alt, document.querySelector('figcaption').textContent],
  'mobile.png': [390, 844, 'Trim on a narrow screen with a stacked URL form', 'Create a short link on your phone using the same form.'],
  'dashboard.png': [1280, 900, 'The owner dashboard showing a recorded redirect', 'Review recent links and track clicks from the owner dashboard.']
}
const choices = document.querySelectorAll('.choices a')
for (const link of choices) {
  const file = link.getAttribute('href')
  const button = document.createElement('button')
  button.type = 'button'
  button.append(...link.childNodes)
  button.setAttribute('aria-pressed', String(file === photo.getAttribute('src')))
  link.replaceWith(button)
  button.addEventListener('click', () => {
    for (const other of document.querySelectorAll('.choices button'))
      other.setAttribute('aria-pressed', String(button === other))
    const [width, height, alt, caption] = captions[file]
    frame.href = photo.src = file
    photo.width = width
    photo.height = height
    photo.alt = alt
    document.querySelector('figcaption').textContent = caption
  })
}
