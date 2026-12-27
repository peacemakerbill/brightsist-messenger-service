package com.brightsist.messenger.dto.request;

import lombok.Data;

@Data
public class ExtendCallLinkRequest {

    /** Hours to add. Defaults to the longest allowed. The link never lasts longer than that from now. */
    private Integer hours;
}
