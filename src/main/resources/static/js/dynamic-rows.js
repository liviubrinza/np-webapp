/*
 * Editable tables with "+ Adaugă" / "Șterge" rows (Configurare > Onorarii, the Onorarii calculator's
 * shares). An add button names its table (data-table, which carries data-next-index) and a
 * <template> (data-template) whose __INDEX__ placeholders become the new row's list index. New rows
 * get indexes past every existing one; gaps left by removed rows bind as blank rows, which the
 * server ignores. Date inputs (.js-date) in a new row get a flatpickr - load the shared
 * fragments/datepicker scripts first.
 */
document.addEventListener('click', function (event) {
    var target = event.target;
    if (target.classList.contains('js-remove-row')) {
        target.closest('tr').remove();
    } else if (target.classList.contains('js-add-row')) {
        var table = document.getElementById(target.dataset.table);
        var index = parseInt(table.dataset.nextIndex, 10);
        table.dataset.nextIndex = index + 1;
        var html = document.getElementById(target.dataset.template).innerHTML.replace(/__INDEX__/g, index);
        var body = table.querySelector('tbody');
        body.insertAdjacentHTML('beforeend', html);
        body.lastElementChild.querySelectorAll('.js-date').forEach(function (input) {
            flatpickr(input);
        });
    }
});
