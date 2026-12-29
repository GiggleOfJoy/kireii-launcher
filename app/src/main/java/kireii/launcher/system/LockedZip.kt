package kireii.launcher.system

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Zip files, plain or with a password. The locked kind is the usual AES-256
 * format for zip files (WinZip AE-2), which unpacking programs on computers
 * open with the password. Names inside a zip are always readable, so the
 * launcher locks a second zip that holds the real files.
 */
object LockedZip {
    private const val ROUNDS = 1000
    private const val KEY = 32
    private const val SALT = 16
    private const val CHECK = 2
    private const val SEAL = 10

    fun plain(files: Map<String, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return out.toByteArray()
    }

    fun locked(name: String, bytes: ByteArray, password: String): ByteArray {
        val salt = ByteArray(SALT).also { SecureRandom().nextBytes(it) }
        val keys = derive(password.toByteArray(), salt, 2 * KEY + CHECK)
        val data = crypt(bytes, keys.copyOfRange(0, KEY))
        val seal = mac(keys.copyOfRange(KEY, 2 * KEY)).doFinal(data).copyOf(SEAL)
        val body = salt + keys.copyOfRange(2 * KEY, keys.size) + data + seal

        val title = name.toByteArray()
        // AES, version 2, 256 bits, stored without compression.
        val aes = numbers(11) {
            putShort(0x9901.toShort()); putShort(7); putShort(2)
            put('A'.code.toByte()); put('E'.code.toByte()); put(3); putShort(0)
        }
        // Encrypted, name in UTF-8, method 99, 1 January 2026, no checksum.
        val shared = numbers(26) {
            putShort(51); putShort(0x0801); putShort(99); putShort(0)
            putShort(((2026 - 1980) shl 9 or (1 shl 5) or 1).toShort())
            putInt(0); putInt(body.size); putInt(bytes.size)
            putShort(title.size.toShort()); putShort(aes.size.toShort())
        }
        val file = numbers(4) { putInt(0x04034b50) } + shared + title + aes + body
        val directory = numbers(6) { putInt(0x02014b50); putShort(51) } + shared +
            ByteArray(14) + title + aes
        return file + directory + numbers(22) {
            putInt(0x06054b50); putInt(0); putShort(1); putShort(1)
            putInt(directory.size); putInt(file.size); putShort(0)
        }
    }

    fun isLocked(bytes: ByteArray) = bytes.size > 30 &&
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).let {
            it.getInt(0) == 0x04034b50 && it.getShort(8) == 99.toShort()
        }

    /** The one file in a zip made by [locked], or null when the password is wrong. */
    fun unlocked(zip: ByteArray, password: String): ByteArray? {
        if (password.isEmpty()) return null
        val head = ByteBuffer.wrap(zip).order(ByteOrder.LITTLE_ENDIAN)
        val size = head.getInt(18)
        val start = 30 + (head.getShort(26).toInt() and 0xFFFF) + (head.getShort(28).toInt() and 0xFFFF)
        if (size < SALT + CHECK + SEAL || start + size.toLong() > zip.size) throw IOException("zip")
        val end = start + size
        val keys = derive(
            password.toByteArray(), zip.copyOfRange(start, start + SALT), 2 * KEY + CHECK
        )
        val from = start + SALT + CHECK
        if (!zip.copyOfRange(start + SALT, from).contentEquals(keys.copyOfRange(2 * KEY, keys.size))) {
            return null
        }
        val data = zip.copyOfRange(from, end - SEAL)
        val seal = mac(keys.copyOfRange(KEY, 2 * KEY)).doFinal(data).copyOf(SEAL)
        if (!seal.contentEquals(zip.copyOfRange(end - SEAL, end))) return null
        return crypt(data, keys.copyOfRange(0, KEY))
    }

    private fun numbers(size: Int, fill: ByteBuffer.() -> Unit): ByteArray =
        ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN).apply(fill).array()

    private fun mac(key: ByteArray) =
        Mac.getInstance("HmacSHA1").apply { init(SecretKeySpec(key, "HmacSHA1")) }

    /** PBKDF2 with HMAC-SHA1, written out because phones differ on accents in it. */
    private fun derive(password: ByteArray, salt: ByteArray, size: Int): ByteArray {
        val mac = mac(password)
        val out = ByteArrayOutputStream()
        var block = 1
        while (out.size() < size) {
            var round = mac.doFinal(salt + ByteBuffer.allocate(4).putInt(block++).array())
            val sum = round.copyOf()
            repeat(ROUNDS - 1) {
                round = mac.doFinal(round)
                for (i in sum.indices) sum[i] = (sum[i].toInt() xor round[i].toInt()).toByte()
            }
            out.write(sum)
        }
        return out.toByteArray().copyOf(size)
    }

    /** AES in counter mode; this format counts from 1 with the lowest byte first. */
    private fun crypt(bytes: ByteArray, key: ByteArray): ByteArray {
        val blocks = (bytes.size + 15) / 16
        val counters = ByteBuffer.allocate(blocks * 16).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 1..blocks) counters.putLong(i.toLong()).putLong(0)
        val stream = Cipher.getInstance("AES/ECB/NoPadding")
            .apply { init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES")) }
            .doFinal(counters.array())
        return ByteArray(bytes.size) { (bytes[it].toInt() xor stream[it].toInt()).toByte() }
    }
}
