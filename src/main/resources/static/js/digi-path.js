(() => {
  const picker = document.querySelector('[data-digi-picker]');
  const mode = picker.querySelector('select');
  const path = picker.querySelector('input');
  function refresh() {
    const custom = mode.value === 'CUSTOM';
    path.closest('label').hidden = !custom;
    path.required = custom;
  }
  mode.addEventListener('change', refresh);
  path.addEventListener('change', () => {
    path.value = path.value.toUpperCase().split(',').map(hop => hop.trim()).join(',');
  });
  refresh();

  const editor = document.getElementById('station-path-editor');
  if (!editor) return;
  const form = editor.querySelector('form');
  const confirm = document.getElementById('station-path-confirm');
  document.getElementById('edit-station-path').addEventListener('click', () => {
    form.reset();
    refresh();
    editor.showModal();
  });
  editor.querySelector('[data-dialog-cancel]').addEventListener('click', () => editor.close());
  form.addEventListener('submit', event => {
    event.preventDefault();
    confirm.querySelector('p').textContent = mode.value === 'CUSTOM' ? path.value : mode.selectedOptions[0].textContent;
    confirm.showModal();
  });
  confirm.querySelector('[data-dialog-cancel]').addEventListener('click', () => confirm.close());
  document.getElementById('apply-station-path').addEventListener('click', () => form.submit());
})();
