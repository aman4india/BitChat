package com.aman4india.backrow.ui.terms

data class TermsSection(val title: String, val text: String)

/** When these change in a way people have to agree to again, raise TermsSettings.VERSION. */
fun terms(contactEmail: String): List<TermsSection> = listOfNotNull(
    TermsSection("Who can use BackRow", "You must be 18 or older."),
    TermsSection(
        "What isn't allowed",
        "Don't use BackRow to:\n" +
            "• sexually exploit or endanger children in any way\n" +
            "• bully, harass, threaten or stalk anyone\n" +
            "• attack people for their religion, caste, race, gender, sexuality, disability or nationality\n" +
            "• send sexual content to someone who didn't ask for it, or share intimate pictures without consent\n" +
            "• encourage violence, self-harm or crime\n" +
            "• pretend to be someone else\n" +
            "• send spam, scams or harmful files\n" +
            "• break the law or other people's rights"
    ),
    TermsSection(
        "Report and block",
        "To report a message, touch and hold it. To report a person, open your chat with them and use its menu. You " +
            "can also report a status while viewing it. The report opens in your email app, and you choose whether to send it.\n\n" +
            "Blocking someone stops their messages, files and statuses on your phone straight away. In a class, you " +
            "can also ask whoever started it to remove them.\n\n" +
            "If someone is in danger, contact the police first."
    ),
    TermsSection(
        "Your messages",
        "What you write stays yours, and you are responsible for it. Messages are stored on your phone and on the " +
            "phones you send them to. BackRow has no server that keeps them, so we can't read, delete or restore them. " +
            "Deleting a chat on your phone doesn't delete it on other phones.\n\n" +
            "If you break these terms, the evidence in a report can be passed to the authorities."
    ),
    TermsSection(
        "Passing on messages",
        "Your phone may carry encrypted texts for other people nearby, and theirs may carry yours. Nobody in between " +
            "can read them. Texts can also go through public internet relays that we don't run."
    ),
    TermsSection(
        "No guarantees",
        "Messages can arrive late or not at all. Don't rely on BackRow in an emergency. It is provided as it is, and " +
            "as far as the law allows, we aren't liable for losses from using it."
    ),
    TermsSection("Changes", "If these terms change in a way that matters, BackRow asks you to agree again."),
    contactEmail.takeIf { it.isNotBlank() }?.let { TermsSection("Contact", "Questions about these terms: $it") }
)
