package com.example.waiter.util;

/**
 * Input validation utility class
 * Validates and sanitizes user input
 */
public class InputValidator {
    
    /**
     * Validate password input
     */
    public static boolean isValidPassword(String password) {
        if (password == null || password.isEmpty()) {
            return false;
        }
        if (password.length() < 1) {
            return false;
        }
        return true;
    }
    
    /**
     * Validate numeric input (table number, quantity)
     */
    public static boolean isValidNumber(String input) {
        if (input == null || input.isEmpty()) {
            return false;
        }
        try {
            Integer.parseInt(input);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
    
    /**
     * Validate double input (price, quantity)
     */
    public static boolean isValidDouble(String input) {
        if (input == null || input.isEmpty()) {
            return false;
        }
        try {
            Double.parseDouble(input);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
    
    /**
     * Safely parse double with fallback
     */
    public static double parseDoubleSafe(String input, double fallback) {
        try {
            if (input != null && !input.isEmpty()) {
                return Double.parseDouble(input);
            }
        } catch (NumberFormatException e) {
        }
        return fallback;
    }
    
    /**
     * Safely parse integer with fallback
     */
    public static int parseIntSafe(String input, int fallback) {
        try {
            if (input != null && !input.isEmpty()) {
                return Integer.parseInt(input);
            }
        } catch (NumberFormatException e) {
        }
        return fallback;
    }
    
    /**
     * Sanitize string for display (remove potential injection chars)
     */
    public static String sanitizeString(String input) {
        if (input == null) {
            return "";
        }
        // Remove potentially dangerous characters
        return input.replaceAll("[<>\"'%;()&+]", "");
    }
}
