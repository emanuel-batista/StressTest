import io.github.bonigarcia.wdm.WebDriverManager;
import org.openqa.selenium.By;
import org.openqa.selenium.WebDriver;
import org.openqa.selenium.WebElement;
import org.openqa.selenium.chrome.ChromeDriver;
import org.testng.Assert;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.time.Duration;

public class DemoTest {

    private WebDriver driver;

    @BeforeMethod
    public void setUp() {
        // Configura o ChromeDriver automaticamente
        WebDriverManager.chromedriver().setup();
        driver = new ChromeDriver();
        driver.manage().timeouts().implicitlyWait(Duration.ofSeconds(10));
        driver.get("https://www.saucedemo.com/");
    }

    @Test(priority = 1)
    public void testLoginSucesso() {
        driver.findElement(By.id("user-name")).sendKeys("standard_user");
        driver.findElement(By.id("password")).sendKeys("secret_sauce");
        driver.findElement(By.id("login-button")).click();

        // Verificação (Assertion)
        String urlAtual = driver.getCurrentUrl();
        Assert.assertEquals(urlAtual, "https://www.saucedemo.com/inventory.html");
    }

    @Test(priority = 2)
    public void testAdicionarItemAoCarrinho() {
        // Pré-condição: Fazer login
        testLoginSucesso();

        // Adicionar o primeiro item (Sauce Labs Backpack) ao carrinho
        driver.findElement(By.id("add-to-cart-sauce-labs-backpack")).click();

        // Ir para o carrinho
        driver.findElement(By.className("shopping_cart_link")).click();

        // Verificação (Assertion)
        WebElement itemNoCarrinho = driver.findElement(By.className("inventory_item_name"));
        Assert.assertEquals(itemNoCarrinho.getText(), "Sauce Labs Backpack");
    }

    @AfterMethod
    public void tearDown() {
        if (driver != null) {
            driver.quit();
        }
    }
}