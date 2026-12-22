# Privacy Notice & Private-Beta Terms (Draft for First Login)

**Status:** Draft -- operator must confirm current Gemini API paid-tier billing/data-usage terms in Google AI Studio before upgrading from the observed Free Tier or inviting external beta testers (Phase 4 / Phase 5).  
**Last updated:** 22 December 2026.

## 1. What DakPrep (PostPrep AI) Is
DakPrep (formerly drafted as PostPrep AI) is an **unofficial, invite-only study tool** for India Post staff preparing for MTS, Postman/Mail Guard, and PA/SA LDCE exams. It is not affiliated with or endorsed by the Department of Posts, Government of India.

## 2. Data We Collect (v1 Private Beta)
When you sign in with Google (allowlisted Gmail IDs only), we store:
- Your Gmail address and display name (for allowlist login).
- Your selected exam track(s), Postal Circle, preferred language, and reading level.
- Your practice/mock answers, reported questions, and live follow-up counts (to enforce the daily cap and improve question accuracy).

We do **not** ask for your Employee ID, Aadhaar, phone number, home address, or government credentials. Please do not type personal or internal departmental data into follow-up questions.

## 3. How AI Is Used
- Practice and mock questions are pre-generated and human-checked against official clauses.
- Live follow-up questions are sent to our configured AI provider (`gemini-3.5-flash-lite` via Google AI Studio API, or optional local `gemma3:4b` via Ollama). Under Google Gemini API terms, **Free Tier** requests may be used by Google to improve models and may be reviewed by humans, whereas **Paid Tier** requests are not used to train Google's models. During Phase 2 development, observed quota behavior matched the Free Tier (30,000 embed tokens/min); **no student/personal data should be sent to the Gemini API until paid billing is enabled and verified in Google AI Studio.**
- Always verify critical exam rules against the official Department of Posts notification linked in the citation, and use **"Report this answer"** whenever something looks outdated or wrong.

## 4. Retention & Deletion
- **Retention period:** Beta account and practice data are kept for the duration of the private beta and deleted within **30 days** after the beta ends (or earlier upon request).
- **How to request deletion:** Email **`anil.791120@gmail.com`** from your allowlisted Gmail address; your account and practice history will be deleted within **14 days**.
