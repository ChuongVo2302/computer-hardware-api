package com.example.hardwarestore.product;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ProductSpecificationsTest {

    @Test
    void searchTextIsSplitOnSpacesAndHyphensAndLowerCased() {
        assertThat(ProductSpecifications.searchWords("  Intel-Core  i5--14600K "))
                .containsExactly("intel", "core", "i5", "14600k");
    }

    @Test
    void repeatedWordsCountOnce() {
        assertThat(ProductSpecifications.searchWords("rtx RTX rtx 4070")).containsExactly("rtx", "4070");
    }

    @Test
    void onlyTheFirstWordsAreUsed() {
        assertThat(ProductSpecifications.searchWords("a b c d e f g"))
                .hasSize(ProductSpecifications.MAX_SEARCH_WORDS)
                .containsExactly("a", "b", "c", "d", "e");
    }

    @Test
    void textWithOnlySeparatorsHasNoWords() {
        assertThat(ProductSpecifications.searchWords(" - -- ")).isEmpty();
    }
}
