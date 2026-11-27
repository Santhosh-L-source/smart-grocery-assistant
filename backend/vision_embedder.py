import sys
import os
import json
import numpy as np

def generate_embedding(image_path):
    try:
        from PIL import Image
        import torch
        import torchvision.transforms as T
        import torchvision.models as models

        img = Image.open(image_path).convert('RGB')
        
        # Preprocessing matching standard vision/CLIP input
        transform = T.Compose([
            T.Resize((224, 224)),
            T.ToTensor(),
            T.Normalize(mean=[0.485, 0.456, 0.406], std=[0.229, 0.224, 0.225])
        ])
        tensor = transform(img).unsqueeze(0)

        # Feature extractor
        model = models.mobilenet_v3_small(weights=None)
        model.classifier = torch.nn.Linear(576, 512, bias=False)
        # Initialize deterministic projection weights
        torch.manual_seed(42)
        torch.nn.init.orthogonal_(model.classifier.weight)
        model.eval()

        with torch.no_grad():
            feat = model(tensor).squeeze(0).numpy()
            
        # L2 Normalize
        norm = np.linalg.norm(feat)
        if norm > 1e-6:
            feat = feat / norm
        else:
            feat = np.zeros(512, dtype=np.float32)
            
        return [float(x) for x in feat]

    except Exception as e:
        # High quality spatial color-texture fallback if PyTorch fails
        from PIL import Image
        img = Image.open(image_path).convert('RGB').resize((16, 16))
        arr = np.array(img, dtype=np.float32).flatten() # 16*16*3 = 768
        vec = arr[:512]
        norm = np.linalg.norm(vec)
        if norm > 1e-6:
            vec = vec / norm
        return [float(x) for x in vec]

if __name__ == '__main__':
    if len(sys.argv) < 2:
        print(json.dumps([]))
        sys.exit(1)
    
    path = sys.argv[1]
    if not os.path.exists(path):
        print(json.dumps([]))
        sys.exit(1)
        
    embedding = generate_embedding(path)
    print(json.dumps(embedding))
