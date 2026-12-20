package dev.anchorlight.kringlecrate;

import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockbukkit.mockbukkit.entity.PlayerMock;

import static org.junit.jupiter.api.Assertions.assertTrue;

class GiftsCommandTest extends KringleTestBase {

    private PlayerMock alice;
    private PlayerMock bob;

    @BeforeEach
    void twoPlayers() {
        alice = server.addPlayer("Alice");
        bob = server.addPlayer("Bob");
    }

    @Test
    void showsSubmittedItemGifts() {
        joinAll(Phase.REVEAL, alice, bob);
        alice.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND, 3));
        alice.performCommand("kc submit");
        drain(alice);

        alice.performCommand("kc gifts");

        String output = drain(alice);
        assertTrue(output.contains("1"), "should show gift count");
        assertTrue(output.contains("3x diamond"), "should list the item");
    }

    @Test
    void showsMultipleGifts() {
        joinAll(Phase.REVEAL, alice, bob);
        alice.getInventory().setItemInMainHand(new ItemStack(Material.DIAMOND, 3));
        alice.performCommand("kc submit");
        alice.getInventory().setItemInMainHand(new ItemStack(Material.GOLD_INGOT, 5));
        alice.performCommand("kc submit");
        drain(alice);

        alice.performCommand("kc gifts");

        String output = drain(alice);
        assertTrue(output.contains("2"), "should show gift count");
        assertTrue(output.contains("3x diamond"));
        assertTrue(output.contains("5x gold ingot"));
    }

    @Test
    void showsCurrencyGifts() {
        FakeEconomy economy = attachEconomy();
        economy.set(alice, 100);
        joinAll(Phase.REVEAL, alice, bob);
        alice.performCommand("kc submit currency 25");
        drain(alice);

        alice.performCommand("kc gifts");

        String output = drain(alice);
        assertTrue(output.contains("25.00 coins"));
    }

    @Test
    void noGiftsMessage() {
        joinAll(Phase.REVEAL, alice, bob);
        recipientOf(alice);

        alice.performCommand("kc gifts");

        assertTrue(drain(alice).contains("not submitted any gifts yet"));
    }

    @Test
    void noRecipientMessage() {
        joinAll(Phase.REVEAL, alice, bob);

        PlayerMock outsider = server.addPlayer("Outsider");
        outsider.performCommand("kc gifts");

        assertTrue(drain(outsider).contains("do not have an assigned recipient"));
    }
}
