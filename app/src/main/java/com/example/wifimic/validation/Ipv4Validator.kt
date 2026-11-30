package com.example.wifimic.validation

object Ipv4Validator {

    sealed class ValidationResult {
        object Valid : ValidationResult()
        data class Invalid(val reason: String) : ValidationResult()
    }

    /**
     * Strictly validates whether [ip] is a valid dotted-decimal IPv4 address suitable for UDP streaming target.
     */
    fun validateIp(ip: String?): ValidationResult {
        if (ip == null) {
            return ValidationResult.Invalid("IP address cannot be null")
        }

        val trimmed = ip.trim()
        if (trimmed.isEmpty()) {
            return ValidationResult.Invalid("IP address cannot be empty")
        }

        val parts = trimmed.split(".")
        if (parts.size != 4) {
            return ValidationResult.Invalid("IPv4 address must contain exactly 4 octets (e.g. 192.168.1.100)")
        }

        val octets = IntArray(4)
        for (i in 0..3) {
            val part = parts[i]
            if (part.isEmpty()) {
                return ValidationResult.Invalid("Octet ${i + 1} is empty")
            }
            if (part.length > 1 && part.startsWith("0")) {
                return ValidationResult.Invalid("Octet ${i + 1} has leading zero")
            }
            val octetVal = part.toIntOrNull()
                ?: return ValidationResult.Invalid("Octet ${i + 1} ('$part') is not a valid number")
            if (octetVal !in 0..255) {
                return ValidationResult.Invalid("Octet ${i + 1} ('$octetVal') is out of range 0..255")
            }
            octets[i] = octetVal
        }

        // Check reserved / special IPv4 ranges
        val firstOctet = octets[0]

        if (octets[0] == 0 && octets[1] == 0 && octets[2] == 0 && octets[3] == 0) {
            return ValidationResult.Invalid("0.0.0.0 is not a valid target destination")
        }

        if (firstOctet in 224..239) {
            return ValidationResult.Invalid("Multicast IP range (224.0.0.0/4) is not supported")
        }

        if (octets[0] == 255 && octets[1] == 255 && octets[2] == 255 && octets[3] == 255) {
            return ValidationResult.Invalid("255.255.255.255 broadcast address is not supported")
        }

        return ValidationResult.Valid
    }

    /**
     * Validates whether [portStr] is a valid UDP port number in range 1..65535.
     */
    fun validatePort(portStr: String?): ValidationResult {
        if (portStr == null || portStr.trim().isEmpty()) {
            return ValidationResult.Invalid("Port cannot be empty")
        }
        val port = portStr.trim().toIntOrNull()
            ?: return ValidationResult.Invalid("Port must be a number")
        if (port !in 1..65535) {
            return ValidationResult.Invalid("Port must be between 1 and 65535")
        }
        return ValidationResult.Valid
    }

    fun isValidIp(ip: String?): Boolean = validateIp(ip) is ValidationResult.Valid

    fun isValidPort(portStr: String?): Boolean = validatePort(portStr) is ValidationResult.Valid
}
