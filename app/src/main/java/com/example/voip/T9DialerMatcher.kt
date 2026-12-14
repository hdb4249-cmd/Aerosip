package com.example.voip

import com.example.data.Contact

/**
 * Pure T9 & phone-number contact matcher for the VoIP dialpad.
 * Converts alphabetic contact names to ITU E.161 keypad digits so typing "254" matches "Alice".
 */
object T9DialerMatcher {

    fun toT9Digits(text: String): String {
        val sb = StringBuilder(text.length)
        for (ch in text.lowercase()) {
            when (ch) {
                in '0'..'9' -> sb.append(ch)
                'a', 'b', 'c' -> sb.append('2')
                'd', 'e', 'f' -> sb.append('3')
                'g', 'h', 'i' -> sb.append('4')
                'j', 'k', 'l' -> sb.append('5')
                'm', 'n', 'o' -> sb.append('6')
                'p', 'q', 'r', 's' -> sb.append('7')
                't', 'u', 'v' -> sb.append('8')
                'w', 'x', 'y', 'z' -> sb.append('9')
                '*', '#', '+' -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun normalizePhoneDigits(phone: String): String =
        phone.filter { it.isDigit() || it == '+' || it == '*' || it == '#' }

    fun matches(contact: Contact, rawQuery: String): Boolean {
        val query = rawQuery.trim()
        if (query.isEmpty()) return false

        val queryDigits = normalizePhoneDigits(query)
        val phoneDigits = normalizePhoneDigits(contact.phone)
        if (queryDigits.isNotEmpty() && phoneDigits.contains(queryDigits)) {
            return true
        }
        if (contact.phone.contains(query, ignoreCase = true) ||
            contact.name.contains(query, ignoreCase = true)
        ) {
            return true
        }

        val pureNumericQuery = query.filter { it.isDigit() }
        if (pureNumericQuery.isNotEmpty()) {
            val fullNameT9 = toT9Digits(contact.name)
            if (fullNameT9.contains(pureNumericQuery)) return true
            // Also check word-initial acronym T9 (e.g., "27" matches "Alice Smith" -> A(2) S(7))
            val initialsT9 = contact.name
                .split(Regex("\\s+"))
                .mapNotNull { it.firstOrNull() }
                .joinToString("") { toT9Digits(it.toString()) }
            if (initialsT9.startsWith(pureNumericQuery)) return true
        }
        return false
    }

    fun filterContacts(contacts: List<Contact>, query: String, limit: Int = 4): List<Contact> {
        if (query.isBlank()) return emptyList()
        return contacts
            .filter { matches(it, query) }
            .sortedWith(
                compareByDescending<Contact> { it.isFavorite }
                    .thenBy { it.name.lowercase() }
            )
            .take(limit)
    }
}
