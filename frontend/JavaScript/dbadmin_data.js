const tableSelect = document.getElementById("dbadmin-table-select");
const recordSelect = document.getElementById("dbadmin-record-select");
const editForm = document.getElementById("dbadmin-edit-form");
const deleteForm = document.getElementById("dbadmin-delete-form");
const fields = document.getElementById("dbadmin-form-fields");
const feedback = document.getElementById("dbadmin-feedback");
const saveButton = document.getElementById("dbadmin-save");
const deleteButton = document.getElementById("dbadmin-delete");

// Search controls shared by both pages.
const searchInput = document.getElementById("dbadmin-search");
const clearSearchButton = document.getElementById("dbadmin-clear-search");
const rowCount = document.getElementById("dbadmin-row-count");
const noResults = document.getElementById("dbadmin-no-results");

function getSearchTerm() {

    return searchInput
        ? searchInput.value.trim().toLowerCase()
        : "";
}

// Updates the number of matching records.
function updateSearchCount(matching, total) {

    if (rowCount) {

        rowCount.textContent =
            `Showing ${matching} of ${total} ${tableSelect.value} records`;
    }

    if (noResults) {

        noResults.hidden =
            matching !== 0 || getSearchTerm() === "";
    }
}

// Searches records on the database view page.
function filterViewRecords() {

    const container = document.getElementById(
        "dbadmin-table-container"
    );

    if (!container) {
        return;
    }

    const searchTerm = getSearchTerm();

    const rows = container.querySelectorAll(
        ".dbadmin-table tbody tr"
    );

    let matching = 0;

    for (const row of rows) {

        const searchableText =
            row.textContent.toLowerCase();

        const matches =
            searchableText.includes(searchTerm);

        row.hidden = !matches;

        if (matches) {
            matching++;
        }
    }

    updateSearchCount(matching, rows.length);
}

// Checks whether an editable record matches the search.
function recordMatchesSearch(record, searchTerm) {

    const searchableValues = [

        record.value,
        record.textContent,
        ...Object.values(record.dataset)

    ];

    const searchableText = searchableValues
        .join(" ")
        .toLowerCase();

    return searchableText.includes(searchTerm);
}

// Creates an editable form field.
function addField(label, name, value, multiline = false) {

    const wrapper = document.createElement("label");
    const heading = document.createElement("span");

    heading.className = "dbadmin-label";
    heading.textContent = label;

    const control = document.createElement(
        multiline ? "textarea" : "input"
    );

    control.className = "dbadmin-input";
    control.name = name;
    control.value = value || "";

    control.required = ![
        "answer", "evidenceSource", "explanation"
    ].includes(name);

    if (multiline) {
        control.rows = 5;
    }

    wrapper.append(heading, control);
    fields.appendChild(wrapper);
}

// Displays the currently selected record.
function showSelectedRecord() {

    fields.replaceChildren();
    feedback.textContent = "";

    const selected = recordSelect.selectedOptions[0];
    const exists = Boolean(selected && selected.value);

    saveButton.disabled = !exists;
    deleteButton.disabled = !exists;

    if (!exists) {

        editForm.removeAttribute("action");
        deleteForm.removeAttribute("action");

        feedback.textContent =
            recordSelect.options.length === 0
                ? "No matching records available."
                : "Select a record to edit.";

        return;
    }

    const table = tableSelect.value;
    const id = encodeURIComponent(selected.value);

    editForm.action = `/dbadmin/update/${table}/${id}`;
    deleteForm.action = `/dbadmin/delete/${table}/${id}`;

    if (table === "saved_query") {

        addField(
            "Question",
            "question",
            selected.dataset.question
        );

        addField(
            "Answer",
            "answer",
            selected.dataset.answer,
            true
        );

    } else if (table === "claim_result") {

        const parent = document.createElement("p");

        parent.textContent =
            `Saved query ID: ${selected.dataset.queryId}`;

        fields.appendChild(parent);

        addField(
            "Claim",
            "claimText",
            selected.dataset.claimText,
            true
        );

        const wrapper = document.createElement("label");
        const label = document.createElement("span");

        label.className = "dbadmin-label";
        label.textContent = "Verdict";

        const verdict = document.createElement("select");

        verdict.className = "dbadmin-select";
        verdict.name = "verdict";
        verdict.required = true;

        const allowed = [
            "Supported",
            "Contradicted",
            "Insufficient evidence",
            "Unchecked",
            "Unresolved"
        ];

        if (!allowed.includes(selected.dataset.verdict)) {

            const placeholder = new Option(
                "Select a valid verdict", "", true, true
            );

            placeholder.disabled = true;
            verdict.add(placeholder);
        }

        for (const value of allowed) {

            verdict.add(new Option(
                value,
                value,
                false,
                selected.dataset.verdict === value
            ));
        }

        wrapper.append(label, verdict);
        fields.appendChild(wrapper);

        addField(
            "Evidence Source",
            "evidenceSource",
            selected.dataset.evidenceSource,
            true
        );

        addField(
            "Explanation",
            "explanation",
            selected.dataset.explanation,
            true
        );

    } else {

        addField(
            "Username",
            "username",
            selected.dataset.username
        );

        const wrapper = document.createElement("label");
        const label = document.createElement("span");

        label.className = "dbadmin-label";
        label.textContent = "Role";

        const roleSelect = document.createElement("select");

        roleSelect.className = "dbadmin-select";
        roleSelect.name = "role";

        for (const role of ["USER", "ADMIN", "DB_ADMIN"]) {

            const option = new Option(role, role);

            option.selected = selected.dataset.role === role;

            roleSelect.add(option);
        }

        wrapper.append(label, roleSelect);
        fields.appendChild(wrapper);
    }
}

// Loads and filters records in the editor dropdown.
function showTableRecords(preserveSelection = false) {

    const sources = {

        saved_query: "dbadmin-source-queries",
        app_user: "dbadmin-source-users",
        claim_result: "dbadmin-source-claims"
    };

    const source = document.getElementById(
        sources[tableSelect.value]
    );

    const previousSelection = recordSelect.value;
    const searchTerm = getSearchTerm();

    recordSelect.replaceChildren();

    const records = source
        ? Array.from(source.options)
        : [];

    let matching = 0;

    for (const record of records) {

        if (recordMatchesSearch(record, searchTerm)) {

            const option = record.cloneNode(true);

            recordSelect.appendChild(option);

            matching++;
        }
    }

    recordSelect.disabled = matching === 0;

    updateSearchCount(matching, records.length);

    // Preserve the selected record if it still matches.
    if (preserveSelection) {

        const stillAvailable = Array.from(
            recordSelect.options
        ).some(option =>
            option.value === previousSelection
        );

        if (previousSelection && stillAvailable) {

            recordSelect.value = previousSelection;

            // Preserve any unsaved changes to the selected record.
            return;
        }

        // Require the administrator to select a matching record.
        recordSelect.selectedIndex = -1;
    }

    showSelectedRecord();
}

// Initialize database view searching.
if (document.body.dataset.dbadminPage === "view") {

    if (searchInput) {

        searchInput.addEventListener(
            "input", filterViewRecords
        );
    }

    if (clearSearchButton && searchInput) {

        clearSearchButton.addEventListener("click", () => {

            searchInput.value = "";

            filterViewRecords();

            searchInput.focus();
        });
    }

    filterViewRecords();
}

// Initialize the database record editor.
if (tableSelect && recordSelect && editForm &&
    deleteForm && fields && feedback &&
    saveButton && deleteButton) {

    // Reset the search when switching database tables.
    tableSelect.addEventListener("change", () => {

        if (searchInput) {
            searchInput.value = "";
        }

        showTableRecords();
    });

    recordSelect.addEventListener(
        "change", showSelectedRecord
    );

    if (searchInput) {

        searchInput.addEventListener("input", () => {

            showTableRecords(true);
        });
    }

    if (clearSearchButton && searchInput) {

        clearSearchButton.addEventListener("click", () => {

            searchInput.value = "";

            showTableRecords(true);

            searchInput.focus();
        });
    }

    document.getElementById("dbadmin-cancel")
        .addEventListener("click", showSelectedRecord);

    editForm.addEventListener("submit", event => {

        const selected = recordSelect.selectedOptions[0];

        if (!selected || !selected.value) {

            event.preventDefault();

            feedback.textContent =
                "Please select a record before saving.";

            return;
        }

        if (tableSelect.value !== "saved_query") {
            return;
        }

        const data = new FormData(editForm);

        if (
            data.get("question").trim() !== selected.dataset.question ||
            data.get("answer") !== (selected.dataset.answer || "")
        ) {

            if (!window.confirm(
                "Changing the question or answer permanently clears " +
                "its old claim results and scores. Continue?"
            )) {

                event.preventDefault();
            }
        }
    });

    deleteButton.addEventListener("click", () => {

        if (!recordSelect.value) {
            return;
        }

        if (window.confirm(
            `Permanently delete ${tableSelect.value} ` +
            `record #${recordSelect.value}?`
        )) {

            deleteForm.requestSubmit();
        }
    });

    showTableRecords();
}
