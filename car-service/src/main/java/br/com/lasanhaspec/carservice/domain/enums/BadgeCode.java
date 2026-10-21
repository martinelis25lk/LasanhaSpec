// domain/enums/BadgeCode.java
package br.com.lasanhaspec.carservice.domain.enums;

public enum BadgeCode {
    FIRST_REPORT,          // reported first chronic issue
    VALIDATED_CONTRIBUTOR, // a report reached the useful-vote threshold
    ACTIVE_VOTER,          // cast N votes
    ENGAGED_COMMENTER,     // posted N comments
    EARLY_ADOPTER          // among the first X registered users
}