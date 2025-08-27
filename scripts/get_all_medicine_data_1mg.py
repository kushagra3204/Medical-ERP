"""
Medicine Scraper for 1mg.com
============================

This script scrapes medicine information from 1mg.com including:
- name
- price
- pack size
- company
- composition

Features:
- Uses Selenium for dynamic content loading.
- Parses data with BeautifulSoup.
- Parallel scraping with ProcessPoolExecutor.
- Saves results as CSV under ../data/raw/.
"""

import os
import re
import pandas as pd
from bs4 import BeautifulSoup
from selenium import webdriver
from selenium.webdriver.common.by import By
from selenium.webdriver.support.ui import WebDriverWait
from selenium.webdriver.support import expected_conditions as EC
from concurrent.futures import ProcessPoolExecutor, as_completed

def create_driver():
    """
    Create a headless Chrome WebDriver instance.

    :return: Selenium WebDriver object
    :rtype: webdriver.Chrome
    """
    options = webdriver.ChromeOptions()
    options.add_argument("--headless")
    options.add_argument("--disable-gpu")
    options.add_argument("--no-sandbox")
    options.add_argument("--disable-dev-shm-usage")
    options.add_argument("--window-size=1920,1080")
    return webdriver.Chrome(options=options)

def scrape_medicines(url: str):
    """
    Scrape medicines from a given 1mg.com page.

    :param url: Page URL to scrape
    :type url: str
    :return: List of medicine details (name, price, pack_size, company, composition)
    :rtype: list[dict]
    """
    driver = create_driver()
    driver.get(url)
    results = []

    try:
        WebDriverWait(driver, 3).until(
            EC.presence_of_element_located((By.CLASS_NAME, "style__product-grid___3noQW"))
        )
    except Exception:
        driver.quit()
        return results

    soup = BeautifulSoup(driver.page_source, "html.parser")
    driver.quit()

    container = soup.find("div", class_="style__product-grid___3noQW")
    if container:
        for card in container.find_all("div", class_="style__product-card___1gbex"):
            name_price_div = card.find("div", class_=re.compile("style__font-bold"))
            if not name_price_div:
                continue

            divs = name_price_div.find_all("div")
            name = divs[0].get_text(strip=True) if len(divs) > 0 else "N/A"
            price = divs[1].get_text(strip=True) if len(divs) > 1 else "0"
            price = re.sub(r"[^\d.]", "", price)

            details_div = card.find("div", class_=re.compile("style__flex-column"))
            details = details_div.find_all("div") if details_div else []
            pack_size = details[0].get_text(strip=True) if len(details) > 0 else "N/A"
            company = details[1].get_text(strip=True) if len(details) > 1 else "N/A"

            composition_div = card.find("div", class_=re.compile("style__product-content"))
            composition = composition_div.get_text(strip=True) if composition_div else "N/A"

            results.append({
                "name": name,
                "price": price,
                "pack_size": pack_size,
                "company": company,
                "composition": composition
            })
    return results


def get_max_pages(character: str) -> int:
    """
    Get the maximum number of pages available for a given starting character.

    :param character: Alphabet character (a-z) to filter medicines
    :type character: str
    :return: Maximum number of pages for that character
    :rtype: int
    """
    driver = create_driver()
    url = f"https://www.1mg.com/drugs-all-medicines?label={character}"
    driver.get(url)

    try:
        WebDriverWait(driver, 3).until(
            EC.presence_of_element_located((By.CLASS_NAME, "list-pagination"))
        )
        soup = BeautifulSoup(driver.page_source, "html.parser")
        ul = soup.find("ul", class_="list-pagination")
        driver.quit()

        if ul:
            li_items = ul.find_all("li")
            return int(li_items[-2].get_text(strip=True))
    except Exception:
        driver.quit()
        return 1

    return 1

if __name__ == "__main__":
    """
    Main entry point for the scraper.

    Iterates over characters A-Z, determines max pages, scrapes in parallel,
    and saves results to ../data/raw/medicines_data_1mg.csv
    """
    all_results = []
    start_character = "a"
    tasks = []

    for i in range(26):
        character = chr(ord(start_character) + i)
        max_pages = get_max_pages(character)

        for page in range(1, max_pages + 1):
            url = f"https://www.1mg.com/drugs-all-medicines?label={character}&page={page}"
            tasks.append(url)

    print(f"Total pages to scrape: {len(tasks)}")

    with ProcessPoolExecutor(max_workers=5) as executor:
        future_to_url = {executor.submit(scrape_medicines, url): url for url in tasks}
        for future in as_completed(future_to_url):
            url = future_to_url[future]
            try:
                data = future.result()
                all_results.extend(data)
                print(f"Finished {url} ({len(data)} medicines)")
            except Exception as e:
                print(f"Error scraping {url}: {e}")

    df = pd.DataFrame(all_results)
    save_path = "../data/raw/medicines_data_1mg.csv"
    os.makedirs(os.path.dirname(save_path), exist_ok=True)
    df.to_csv(save_path, index=False, encoding="utf-8-sig")
    print(f"Done. Scraped {len(all_results)} medicines total. Saved to {save_path}")