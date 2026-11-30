package com.example.wifimic.validation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Ipv4ValidatorTest {

    @Test
    fun testValidIpv4Addresses() {
        assertTrue(Ipv4Validator.isValidIp("192.168.1.100"))
        assertTrue(Ipv4Validator.isValidIp("10.0.0.1"))
        assertTrue(Ipv4Validator.isValidIp("172.16.254.1"))
        assertTrue(Ipv4Validator.isValidIp(" 192.168.1.1 "))
        assertTrue(Ipv4Validator.isValidIp("127.0.0.1"))
    }

    @Test
    fun testInvalidIpv4Addresses() {
        assertFalse(Ipv4Validator.isValidIp(""))
        assertFalse(Ipv4Validator.isValidIp(null))
        assertFalse(Ipv4Validator.isValidIp("192.168.1"))
        assertFalse(Ipv4Validator.isValidIp("192.168.1.256"))
        assertFalse(Ipv4Validator.isValidIp("abc.def.ghi.jkl"))
        assertFalse(Ipv4Validator.isValidIp("0.0.0.0"))
        assertFalse(Ipv4Validator.isValidIp("224.0.0.1"))
        assertFalse(Ipv4Validator.isValidIp("255.255.255.255"))
        assertFalse(Ipv4Validator.isValidIp("192.168.01.1"))
    }

    @Test
    fun testValidPortNumbers() {
        assertTrue(Ipv4Validator.isValidPort("50005"))
        assertTrue(Ipv4Validator.isValidPort("80"))
        assertTrue(Ipv4Validator.isValidPort("65535"))
    }

    @Test
    fun testInvalidPortNumbers() {
        assertFalse(Ipv4Validator.isValidPort(""))
        assertFalse(Ipv4Validator.isValidPort(null))
        assertFalse(Ipv4Validator.isValidPort("0"))
        assertFalse(Ipv4Validator.isValidPort("65536"))
        assertFalse(Ipv4Validator.isValidPort("-1"))
        assertFalse(Ipv4Validator.isValidPort("abc"))
    }
}
