function showError(message) {
    const error = document.getElementById("errorMessage");
    error.textContent = message;
    error.hidden = false;
}

function clearError() {
    const error = document.getElementById("errorMessage");
    error.textContent = "";
    error.hidden = true;
}

function clearServerError() {
    const error = document.getElementById("serverError");

    if (error) {
        error.hidden = true;
    }
}

function showLoading() {
    const loading = document.getElementById("loadingMessage");
    const mode = document.getElementById("mode");

    loading.textContent = mode && mode.value === "manual"
        ? "Verifying your answer..."
        : "Processing your question...";

    loading.hidden = false;

    document.getElementById("submitButton").disabled = true;
}

function hideLoading() {
    document.getElementById("loadingMessage").hidden = true;
    document.getElementById("submitButton").disabled = false;
}

// Updates the frontend based on the selected operating mode.
function updateMode() {
    const mode = document.getElementById("mode");
    const answerSection = document.getElementById("manualAnswerSection");
    const manualAnswer = document.getElementById("manualAnswer");
    const description = document.getElementById("modeDescription");
    const submitButton = document.getElementById("submitButton");

    // Offline Test Mode does not have a mode selector.
    if (!mode || !answerSection || !manualAnswer) {
        return;
    }

    const isManual = mode.value === "manual";

    answerSection.hidden = !isManual;
    manualAnswer.required = isManual;
    manualAnswer.disabled = !isManual;

    if (isManual) {
        description.textContent =
            "Submit your own AI-generated answer for verification.";

        submitButton.textContent = "Verify Answer";
    } else {
        description.textContent =
            "Generate and verify an answer using Gemini.";

        submitButton.textContent = "Generate & Verify";
    }
}

// Validates the question and manual answer before submission.
function validateQuestion(event) {
    const question = document.getElementById("question").value.trim();
    const mode = document.getElementById("mode");
    const manualAnswer = document.getElementById("manualAnswer");

    clearError();

    if (question.length === 0) {
        event.preventDefault();
        showError("Please enter a question before submitting.");
        return;
    }

    if (question.length > 1000) {
        event.preventDefault();
        showError("Questions cannot exceed 1000 characters.");
        return;
    }

    // Validate the answer only when Manual Mode is selected.
    if (mode && mode.value === "manual") {
        const answer = manualAnswer ? manualAnswer.value.trim() : "";

        if (answer.length === 0) {
            event.preventDefault();
            showError("Please enter an AI-generated answer.");
            return;
        }

        if (answer.length > 10000) {
            event.preventDefault();
            showError("Answers cannot exceed 10000 characters.");
            return;
        }
    }

    clearServerError();
    showLoading();
}

// Clears the form while preserving the selected operating mode.
function resetQuestionForm(event) {
    event.preventDefault();

    document.getElementById("question").value = "";

    const manualAnswer = document.getElementById("manualAnswer");

    if (manualAnswer) {
        manualAnswer.value = "";
    }

    clearError();
    clearServerError();
    hideLoading();
    updateMode();
}

function setupQuestionPage() {
    const form = document.getElementById("questionForm");
    const question = document.getElementById("question");
    const mode = document.getElementById("mode");
    const manualAnswer = document.getElementById("manualAnswer");

    if (!form) return;

    form.addEventListener("submit", validateQuestion);
    form.addEventListener("reset", resetQuestionForm);

    question.addEventListener("input", clearError);

    if (mode) {
        mode.addEventListener("change", function () {
            clearError();
            clearServerError();
            updateMode();
        });
    }

    if (manualAnswer) {
        manualAnswer.addEventListener("input", clearError);
    }

    // Preserve the mode selected by the backend.
    updateMode();
}

document.addEventListener("DOMContentLoaded", setupQuestionPage);

// Restore the submit button when navigating back to the page.
window.addEventListener("pageshow", function () {
    if (document.getElementById("questionForm")) {
        hideLoading();
        updateMode();
    }
});
