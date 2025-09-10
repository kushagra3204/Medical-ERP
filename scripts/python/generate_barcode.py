import barcode
from barcode.writer import ImageWriter

# Choose barcode format (EAN13, Code128, etc.)
number = "123456789102"  
ean = barcode.get("ean13", number, writer=ImageWriter())

# Save barcode as PNG
filename = ean.save("barcode")
print("Barcode saved as:", filename)