package com.example.faceattendance.util

import java.security.SecureRandom

object CredentialGenerator {
    private const val LETTERS = "abcdefghjkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ" // no i, l, o, I, L, O
    private const val DIGITS = "23456789" // no 0, 1
    private val ROLL_NO_REGEX = Regex("^[A-Za-z0-9._-]{1,32}$")

    const val STUDENT_EMAIL_DOMAIN = "school.demo"

    fun isValidRollNo(rollNo: String): Boolean = ROLL_NO_REGEX.matches(rollNo.trim())

    /** Student login: rollno@school.demo (lowercased). */
    fun emailForRollNo(rollNo: String): String = "${rollNo.trim().lowercase()}@$STUDENT_EMAIL_DOMAIN"

    /** Random temporary password with at least one letter and one digit; ambiguous characters excluded. */
    fun temporaryPassword(length: Int = 8): String {
        require(length >= 8)
        val rnd = SecureRandom()
        val all = LETTERS + DIGITS
        val chars = mutableListOf(
            LETTERS[rnd.nextInt(LETTERS.length)],
            DIGITS[rnd.nextInt(DIGITS.length)]
        )
        repeat(length - 2) { chars.add(all[rnd.nextInt(all.length)]) }
        chars.shuffle(rnd)
        return chars.joinToString("")
    }
}
